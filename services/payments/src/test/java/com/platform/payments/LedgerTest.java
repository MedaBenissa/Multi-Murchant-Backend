package com.platform.payments;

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
            var ledger = new Ledger(db, new ObjectMapper());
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
