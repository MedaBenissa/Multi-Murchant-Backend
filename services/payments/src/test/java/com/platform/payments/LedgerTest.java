package com.platform.payments;

import com.platform.shared.PartnerHttp;
import tools.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="LEDGER_TEST_URL", matches="jdbc:postgresql://127[.]0[.]0[.]1:.*")
class LedgerTest {
    private final String url = System.getenv("LEDGER_TEST_URL");
    private DriverManagerDataSource source(String suffix) {
        return new DriverManagerDataSource(url + suffix, System.getenv("PGUSER"), System.getenv("PGPASSWORD"));
    }

    @Test void stripeResumesAfterLostResponseAndRefundsTheOriginalIntent() throws Exception {
        String schema="stripe_"+UUID.randomUUID().toString().replace("-","");
        var admin=new JdbcTemplate(source(""));
        admin.execute("create schema "+schema);
        try {
            var ds=source("?currentSchema="+schema);
            new ResourceDatabasePopulator(new ClassPathResource("db/migration/V1__payments.sql"),
                    new ClassPathResource("db/migration/V3__provider_references.sql"),
                    new ClassPathResource("db/shared/V0_1__delivery.sql")).execute(ds);
            var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
            var db=new JdbcTemplate(ds);
            var json=new ObjectMapper();
            var ledger=new Ledger(db,json,"stripe");
            UUID id=UUID.randomUUID(), refund=UUID.randomUUID();
            var capture=new Operation(1,id,"CAPTURE","ORDER",3,id,BigDecimal.TEN,"EUR",id);
            var credit=new Operation(1,refund,"REFUND","ORDER",3,id,BigDecimal.ONE,"EUR",refund);
            var calls=new ArrayList<String>();
            var http=new PartnerHttp(null,json) {
                @Override public JsonNode request(String circuit,String url,Map<String,String> headers,String body)
                        throws Exception {
                    calls.add(url);
                    if (url.endsWith("/checkout/sessions")) {
                        assertEquals(id.toString(),headers.get("Idempotency-Key"));
                        assertTrue(body.contains("=1000"));
                        throw new java.io.IOException("lost reply");
                    }
                    if (url.endsWith("/refunds")) {
                        assertTrue(body.contains("payment_intent=pi_123"));
                        assertEquals(refund.toString(),headers.get("Idempotency-Key"));
                        return json.valueToTree(Map.of("livemode",false,"id","re_123","amount",100,
                                "currency","eur","status","succeeded","payment_intent","pi_123",
                                "metadata",Map.of("operation",refund.toString(),"merchant","1")));
                    }
                    assertNull(body);
                    boolean list=url.contains("?limit=");
                    if (!list) assertTrue(url.endsWith("/checkout/sessions/cs_test_123"));
                    var session=Map.of("id","cs_test_123","livemode",false,"currency","eur","amount_total",1000,
                            "metadata",Map.of("operation",id.toString(),"merchant","1"),
                            "status",list?"open":"complete","payment_status",list?"unpaid":"paid",
                            "url","https://checkout.stripe.com/test","payment_intent","pi_123");
                    return json.valueToTree(list ? Map.of("has_more",false,"data",List.of(session)) : session);
                }
            };
            var stripe=new StripeCheckout(http,db,"stripe","sk_test_fixture","http://localhost:8080");
            tx.executeWithoutResult(s -> ledger.accept(capture,id));
            var first=ledger.claim().orElseThrow();
            assertThrows(java.io.IOException.class,() -> stripe.process(first));
            db.update("update operations set next_attempt=now()");
            var second=ledger.claim().orElseThrow();
            assertEquals("WAITING",stripe.process(second));
            ledger.waitForBuyer(second);
            assertEquals("https://checkout.stripe.com/test",db.queryForObject("select checkout_url from operations",String.class));
            db.update("update operations set next_attempt=now()");
            var third=ledger.claim().orElseThrow();
            assertEquals("SUCCEEDED",stripe.process(third));
            tx.executeWithoutResult(s -> ledger.finish(third,"SUCCEEDED",0));
            tx.executeWithoutResult(s -> ledger.accept(credit,refund));
            var pending=ledger.claim().orElseThrow();
            assertEquals("SUCCEEDED",stripe.process(pending));
            tx.executeWithoutResult(s -> ledger.finish(pending,"SUCCEEDED",0));
            assertEquals(4,calls.size());
            assertEquals(2,db.queryForObject("select count(*) from operations where state='SUCCEEDED' and checkout_url is null",Integer.class));
        } finally {
            admin.execute("drop schema "+schema+" cascade");
        }
    }

    @Test void retriesLeaseRecoveryConcurrentRefundsAndAtomicOutbox() throws Exception {
        String schema = "test_" + UUID.randomUUID().toString().replace("-","");
        var admin = new JdbcTemplate(source(""));
        admin.execute("create schema " + schema);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var ds = source("?currentSchema=" + schema);
            new ResourceDatabasePopulator(new ClassPathResource("db/migration/V1__payments.sql"),
                    new ClassPathResource("db/migration/V3__provider_references.sql"),
                    new ClassPathResource("db/shared/V0_1__delivery.sql")).execute(ds);
            var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
            var db = new JdbcTemplate(ds);
            var ledger = new Ledger(db, new ObjectMapper(),"simulator");
            UUID id = UUID.randomUUID();
            var op = new Operation(1,id,"CAPTURE","ORDER",1,id,BigDecimal.TEN,"EUR",id);
            List<Callable<Ledger.Receipt>> requests = Collections.nCopies(8,
                    () -> tx.execute(s -> ledger.accept(op,id)));
            Set<Ledger.Receipt> replies = new HashSet<>();
            for (var reply : pool.invokeAll(requests)) replies.add(reply.get());
            assertEquals(1, replies.size());
            assertEquals(1, db.queryForObject("select count(*) from event_inbox",Integer.class));
            var changed = new Operation(1,id,"CAPTURE","ORDER",1,id,BigDecimal.ONE,"EUR",id);
            assertThrows(ResponseStatusException.class, () -> tx.execute(s -> ledger.accept(changed,id)));

            var stalled = tx.execute(s -> ledger.claim().orElseThrow());
            assertTrue(ledger.claim().isEmpty());
            db.update("update operations set next_attempt=now()");
            var resumed = tx.execute(s -> ledger.claim().orElseThrow());
            tx.executeWithoutResult(s -> ledger.finish(stalled,"DECLINED",0));
            tx.executeWithoutResult(s -> { ledger.finish(resumed,"SUCCEEDED",0); s.setRollbackOnly(); });
            assertEquals(0,db.queryForObject("select count(*) from event_outbox",Integer.class));
            assertEquals("UNKNOWN",db.queryForObject("select state from operations",String.class));
            tx.executeWithoutResult(s -> ledger.finish(resumed,"SUCCEEDED",0));
            assertEquals(1,db.queryForObject("select count(*) from event_outbox",Integer.class));

            Callable<Boolean> refund = () -> {
                var r = new Operation(1,UUID.randomUUID(),"REFUND","ORDER",1,id,new BigDecimal("6.00"),"EUR",id);
                try { tx.execute(s -> ledger.accept(r,null)); return true; }
                catch (ResponseStatusException e) { assertEquals(409,e.getStatusCode().value()); return false; }
            };
            var results = pool.invokeAll(List.of(refund,refund));
            assertNotEquals(results.getFirst().get(),results.getLast().get());
        } finally {
            admin.execute("drop schema " + schema + " cascade");
        }
    }
}
