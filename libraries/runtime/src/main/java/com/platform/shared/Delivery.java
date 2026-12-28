package com.platform.shared;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.GetResponse;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.slf4j.*;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** One instance per service. No database lock is held during broker I/O. */
@Component
class Delivery {
    private static final Logger log = LoggerFactory.getLogger(Delivery.class);
    private static final int[] RETRY = {2,8,30};
    private final CircuitBreaker circuit;
    private final CachingConnectionFactory connections;
    private final RabbitTemplate broker;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final EventHandler handler;
    private final String queue;
    private volatile long dead = -1;
    private long nextReport;
    private boolean ready;

    Delivery(CircuitBreakerRegistry registry, JdbcTemplate db, TransactionTemplate tx, ObjectMapper json, ObjectProvider<EventHandler> handlers,
             @Value("${spring.application.name}") String service, @Value("${broker}") String password) {
        this.circuit=registry.circuitBreaker("rabbit");
        this.db=db;
        this.tx=tx;
        this.json=json;
        this.queue=service+".v1";
        this.handler=handlers.getIfAvailable();
        connections = new CachingConnectionFactory("rabbit");
        connections.setUsername("platform");
        connections.setPassword(password);
        connections.setConnectionTimeout(2500);
        connections.getRabbitConnectionFactory().setChannelRpcTimeout(4000);
        connections.getRabbitConnectionFactory().setHandshakeTimeout(4000);
        connections.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        connections.setPublisherReturns(true);
        broker = new RabbitTemplate(connections);
        broker.setMandatory(true);
    }

    @PreDestroy void close() { connections.destroy(); }
    String status() { return circuit.getState().name(); }
    long deadLetters() { return dead; }

    @Scheduled(fixedDelay = 350)
    void tick() {
        if (!circuit.tryAcquirePermission()) return;
        long started = System.nanoTime();
        try {
            if (!ready) {
                broker.execute(ch -> {
                    ch.queueDeclare(queue,true,false,false,null);
                    ch.queueDeclare(queue+".dead",true,false,false,null);
                    for (int seconds: RETRY) {
                        ch.queueDeclare(queue+".retry."+seconds,true,false,false,Map.of(
                                "x-message-ttl",1000*seconds,"x-dead-letter-exchange","",
                                "x-dead-letter-routing-key",queue));
                    }
                    return true;
                });
                ready=true;
            }
            if (handler != null) broker.execute(this::consume);
            for (int i=0; i<10 && forward(); i++) { /* bounded batch */ }
            if (System.currentTimeMillis() > nextReport) {
                dead = broker.execute(ch -> ch.messageCount(queue+".dead"));
                log.info("{} deadLetters={} outbox={}",queue,dead,db.queryForMap(
                        "select count(*),min(created_at) as oldest from event_outbox where sent_at is null"));
                nextReport=System.currentTimeMillis()+15000;
            }
            circuit.onSuccess(System.nanoTime()-started,TimeUnit.NANOSECONDS);
        } catch (DataAccessException | TransactionException databaseFailure) {
            // A failed outbox query says nothing about the health of the broker.
            circuit.releasePermission();
            log.warn("Database unavailable for {} delivery",queue);
        } catch (Exception unavailable) {
            ready=false;
            circuit.onError(System.nanoTime()-started,TimeUnit.NANOSECONDS,unavailable);
            log.warn("Delivery delayed {} {}", queue,unavailable.getClass().getSimpleName());
        }
    }

    private boolean forward() throws Exception {
        UUID lease = UUID.randomUUID();
        var rows = db.queryForList("""
                with due as (select event_id,target from event_outbox
                    where sent_at is null and next_attempt <= now()
                    order by next_attempt limit 1 for update skip locked)
                update event_outbox o set claim=?, attempts=attempts+1,
                    next_attempt=now()+interval '10 seconds'
                from due where (o.event_id,o.target)=(due.event_id,due.target) returning o.*
                """, lease);
        if (rows.isEmpty()) return false;
        var row=rows.getFirst();
        String id=row.get("event_id").toString();
        String trace=row.get("correlation_id").toString();
        publish(row.get("target")+".v1",row.get("payload").toString().getBytes(StandardCharsets.UTF_8),id,trace,0);
        db.update("update event_outbox set sent_at=now() where event_id=? and target=? and claim=?",
                row.get("event_id"),row.get("target"),lease);
        log.info("Confirmed eventId={} correlationId={}",id,trace);
        return true;
    }

    private void publish(String route,byte[] body,String id,String trace,int attempts) throws Exception {
        var properties = new MessageProperties();
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setContentType("application/json");
        properties.setMessageId(id);
        properties.setCorrelationId(trace);
        properties.setHeader("attempts",attempts);
        var confirm = new CorrelationData(UUID.randomUUID().toString());
        broker.send("",route,new Message(body,properties),confirm);
        if (!confirm.getFuture().get(4,TimeUnit.SECONDS).isAck() || confirm.getReturned()!=null)
            throw new IllegalStateException("Missing queue or broker rejection");
    }

    private Boolean consume(Channel channel) throws Exception {
        GetResponse delivery = channel.basicGet(queue,false);
        if (delivery == null) return false;
        long tag = delivery.getEnvelope().getDeliveryTag();
        var props=delivery.getProps();
        String id=props.getMessageId();
        try (var ignored=MDC.putCloseable("correlationId",props.getCorrelationId())) {
            try {
                var event=json.readTree(delivery.getBody());
                if (!event.path("eventId").asString("").equals(id)) throw new IllegalArgumentException();
                tx.executeWithoutResult(status -> {
                    if (db.update("insert into event_inbox(event_id) values (?) on conflict do nothing",
                            UUID.fromString(id))==1) handler.accept(event);
                });
            } catch (RuntimeException invalid) {
                int n=props.getHeaders()==null ? 0 : ((Number)props.getHeaders().getOrDefault("attempts",0)).intValue();
                String suffix=n>=0 && n<RETRY.length ? ".retry."+RETRY[n] : ".dead";
                log.warn("Deferring eventId={} to {} reason={}",id,suffix,invalid.getClass().getSimpleName());
                publish(queue+suffix,delivery.getBody(),id,props.getCorrelationId(),n+1);
            }
            channel.basicAck(tag,false);
        } catch (Exception failed) {
            if (channel.isOpen()) channel.basicNack(tag,false,true);
            throw failed;
        }
        return true;
    }
}
