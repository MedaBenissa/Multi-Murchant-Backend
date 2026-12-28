package com.platform.orders;

import com.platform.shared.*;
import java.util.*;
import org.slf4j.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.*;

@Service
class Saga implements EventHandler {
    private static final Logger log=LoggerFactory.getLogger(Saga.class);
    private final JdbcTemplate db;
    private final MerchantClient merchants;
    private final InventoryClient inventory;
    private final PaymentClient payments;
    private final Events events;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    Saga(JdbcTemplate db, MerchantClient merchants, InventoryClient inventory, PaymentClient payments,
         Events events, ObjectMapper json, TransactionTemplate tx) {
        this.db=db;
        this.merchants=merchants;
        this.inventory=inventory;
        this.payments=payments;
        this.events=events;
        this.json=json;
        this.tx=tx;
    }

    // Events wake recovery. The authoritative operation lookup also works during a broker outage.
    @Override public void accept(JsonNode event) {
        if (!"payment.outcome.v1".equals(event.path("type").asString(""))) throw new IllegalArgumentException();
        UUID key=UUID.fromString(event.path("operation").path("operationId").asString(""));
        db.update("""
                update checkouts set due=now() where request_key=? and claim is null
                and state in ('PAYMENT_PENDING','REVIEW')
                """,key);
    }

    @Scheduled(fixedDelay=750)
    void resume() {
        db.queryForList("""
                select request_key from checkouts where due<=now() order by due limit 10
                """,UUID.class).forEach(this::advance);
    }

    void advance(UUID key) {
        UUID claim=UUID.randomUUID();
        try (var ignored=MDC.putCloseable("correlationId",key.toString())) {
            // Lease and commit before any remote I/O. A crashed process loses its claim after 25s.
            var rows=db.queryForList("""
                    update checkouts set claim=?,due=now()+interval '25 seconds',attempts=attempts+1
                    where request_key=? and due<=now() returning *
                    """,claim,key);
            if (rows.isEmpty()) return;
            var work=rows.getFirst();
            try {
                for (int step=0;step<5;step++) {
                    String from=(String) work.get("state");
                    String next=step(work,key,from);
                    if (next.equals(from)) break;
                    boolean done=Set.of("CANCELLED","CONFIRMED","REFUNDED","REFUND_DECLINED").contains(next);
                    if (!Boolean.TRUE.equals(tx.execute(status -> persist(work,key,claim,from,next,done)))) return;
                    log.info("Operation {} moved from {} to {}",key,from,next);
                    if (done) return;
                    work.put("state",next);
                    if (next.equals("REVIEW")) break;
                }
            } catch (Exception unknown) {
                if (unknown instanceof InterruptedException) Thread.currentThread().interrupt();
                log.warn("Resuming {} after {}",key,unknown.getClass().getSimpleName());
            }
            int seconds="REVIEW".equals(work.get("state")) ? 30 : Boolean.TRUE.equals(work.get("hosted")) ? 5 : Resilience.delay((int)work.get("attempts"));
            db.update("""
                    update checkouts set claim=null,due=now()+? * interval '1 second'
                    where request_key=? and claim=?
                    """,seconds,key,claim);
        }
    }

    private boolean persist(Map<String,Object> work,UUID key,UUID claim,String from,String next,boolean done) {
        if (db.update("""
                update checkouts set state=?,amount=?,currency=?,snapshot=?,updated_at=now(),
                    due=case when ? then null else now()+interval '25 seconds' end,
                    claim=case when ? then null else claim end
                where request_key=? and state=? and claim=?
                """,next,work.get("amount"),work.get("currency"),work.get("snapshot"),done,done,key,from,claim)==0) return false;
        if (done) {
            var data=new LinkedHashMap<String,Object>();
            data.put("orderId",work.get("original_order")==null ? work.get("id") : work.get("original_order"));
            data.put("merchantId",work.get("merchant_id"));
            data.put("amount",work.get("amount"));
            data.put("currency",work.get("currency"));
            if ("CONFIRMED".equals(next) && work.get("snapshot") instanceof String snapshot)
                data.put("items",json.readTree(snapshot));
            switch (next) {
                case "CONFIRMED" -> events.send("order.confirmed.v1",key,data,"shipping","erp","notifications");
                case "REFUNDED" -> events.send("refund.succeeded.v1",key,data,"erp","notifications");
                case "REFUND_DECLINED" -> events.send("refund.declined.v1",key,data,"notifications");
                default -> events.send("order.cancelled.v1",key,data,"notifications");
            }
        }
        return true;
    }

    private String step(Map<String,Object> work,UUID key,String state) throws Exception {
        return switch (state) {
            case "PENDING" -> {
                var store=merchants.find((long)work.get("merchant_id"),key);
                if (store.code()==404 || !store.body().path("active").asBoolean()) yield "CANCELLED";
                work.put("currency",store.body().path("currency").asString());
                var hold=inventory.reserve(key,json.readTree((String)work.get("basket")));
                if (hold.code()==409) yield "CANCELLED";
                if (hold.code()!=200) yield state;
                work.put("snapshot",hold.body().path("snapshot").asString(null));
                work.put("amount",hold.body().path("total").decimalValue());
                yield switch(hold.body().path("state").asString()) {
                    case "HELD","LOCKED" -> "RESERVED";
                    case "EXPIRED","RELEASED" -> "CANCELLED";
                    default -> state;
                };
            }
            case "RESERVED" -> {
                var hold=inventory.transition(key,"lock");
                if (hold.code()!=200) yield state;
                yield switch (hold.body().path("state").asString()) {
                    case "LOCKED" -> "PAYMENT_PENDING";
                    case "EXPIRED","RELEASED" -> "CANCELLED";
                    default -> state;
                };
            }
            case "PAYMENT_PENDING","REVIEW" -> payment(work,key,state);
            case "PAID","RELEASING" -> {
                boolean paid=state.equals("PAID");
                var hold=inventory.transition(key,paid?"confirm":"release");
                if (hold.code()!=200) yield state;
                String expected=paid?"COMMITTED":"RELEASED";
                yield expected.equals(hold.body().path("state").asString()) ? (paid?"CONFIRMED":"CANCELLED") : state;
            }
            default -> throw new IllegalStateException(state);
        };
    }

    private String payment(Map<String,Object> work,UUID key,String current) throws Exception {
        boolean refund=work.get("original_order")!=null;
        long merchant=(long)work.get("merchant_id");
        var reply=payments.lookup(merchant,key);
        if (reply.code()==404 && !current.equals("REVIEW")) {
            var op=Map.of("merchantId",merchant,"operationId",key,"kind",refund?"REFUND":"CAPTURE",
                    "subject","ORDER","subjectId",refund?work.get("original_order"):work.get("id"),
                    "captureId",work.get("capture_key"),"amount",work.get("amount"),
                    "currency",work.get("currency"),"correlationId",key);
            var result=payments.submit(key,
                    Map.of("eventId",key,"type","payment.request.v1","operation",op));
            if (result.code()==409) return refund?"REFUND_DECLINED":"REVIEW";
            reply=payments.lookup(merchant,key);
        }
        if (reply.code()!=200) return current;
        String result=reply.body().path("state").asString();
        if ("UNKNOWN".equals(result) && "stripe".equals(reply.body().path("provider").asString("")))
            work.put("hosted",true);
        return outcome(result,refund,current);
    }

    static String outcome(String result,boolean refund,String current) {
        return switch (result) {
            case "SUCCEEDED" -> refund?"REFUNDED":"PAID";
            case "DECLINED" -> refund?"REFUND_DECLINED":"RELEASING";
            case "REVIEW" -> "REVIEW";
            default -> current;
        };
    }
}
