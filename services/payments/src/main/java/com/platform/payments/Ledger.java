package com.platform.payments;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.*;

@Service
class Ledger {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    private final String mode;

    Ledger(JdbcTemplate db, ObjectMapper json, @Value("${payments.mode:simulator}") String mode) {
        this.mode = mode;
        this.db = db;
        this.json = json;
    }

    record Receipt(int status, String body) {}
    record Work(Operation operation, UUID claim, int attempts, String provider) {}
    record Outcome(UUID eventId, String type, Operation operation, String state, BigDecimal refunded) {}

    @Transactional
    public Receipt accept(Operation op, UUID eventId) {
        // Serialize identical keys, including competing bodies, before inspecting balances.
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?,0))",
                op.merchantId() + "/" + op.operationId());
        var prior = db.queryForList("""
                select request_hash, response, http_status from operations
                where merchant_id=? and operation_id=?
                """, op.merchantId(), op.operationId());
        if (!prior.isEmpty()) {
            var row = prior.getFirst();
            if (!op.fingerprint().equals(row.get("request_hash"))) throw conflict();
            received(eventId);
            return new Receipt((int) row.get("http_status"), (String) row.get("response"));
        }
        if ("REFUND".equals(op.kind())) {
            lockCapture(op);
            op.checkBalance(db.queryForObject("""
                    select c.amount - coalesce((select sum(r.amount) from operations r
                        where r.merchant_id=c.merchant_id and r.capture_id=c.operation_id
                        and r.kind='REFUND' and r.state <> 'DECLINED'),0)
                    from operations c where c.merchant_id=? and c.operation_id=?
                    """, BigDecimal.class, op.merchantId(), op.captureId()));
        }
        String body = json.writeValueAsString(Map.of("operationId", op.operationId(), "status", "ACCEPTED"));
        int created = db.update("""
                insert into operations (merchant_id,operation_id,kind,subject,subject_id,capture_id,
                  amount,currency,request_hash,response,http_status,state,correlation_id,provider)
                values (?,?,?,?,?,?,?,?,?,?,202,'QUEUED',?,?) on conflict do nothing
                """, op.merchantId(), op.operationId(), op.kind(), op.subject(), op.subjectId(),
                op.captureId(), op.amount(), op.currency(), op.fingerprint(), body, op.correlationId(),mode);
        if (created != 1) throw conflict();
        if (!received(eventId)) throw conflict();
        return new Receipt(202, body);
    }

    private boolean received(UUID id) {
        return id == null || db.update("insert into event_inbox(event_id) values (?) on conflict do nothing", id) == 1;
    }

    private void lockCapture(Operation op) {
        if (db.queryForList("""
                select operation_id from operations where merchant_id=? and operation_id=? and kind='CAPTURE'
                  and state='SUCCEEDED' and subject=? and subject_id=? and currency=? and provider=? for update
                """, op.merchantId(), op.captureId(), op.subject(), op.subjectId(), op.currency(),mode).isEmpty()) {
            throw conflict();
        }
    }

    private ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT); }

    // UNKNOWN is durable before sending any bytes to the provider, including on the first attempt.
    @Transactional
    public Optional<Work> claim() { return claim(0,null); }

    @Transactional
    public Optional<Work> claim(long merchant, UUID operation) {
        UUID token = UUID.randomUUID();
        return db.query("""
                with due as (select merchant_id,operation_id from operations
                    where state in ('QUEUED','UNKNOWN') and next_attempt <= now()
                    and (?=0 or (merchant_id=? and operation_id=?))
                    order by next_attempt limit 1 for update skip locked)
                update operations o set state='UNKNOWN',claim=?,attempts=attempts+1,
                    next_attempt=now()+interval '15 seconds'
                from due where o.merchant_id=due.merchant_id and o.operation_id=due.operation_id
                returning o.*
                """, (rs, i) -> new Work(new Operation(rs.getLong("merchant_id"),
                rs.getObject("operation_id", UUID.class), rs.getString("kind"), rs.getString("subject"),
                rs.getLong("subject_id"), rs.getObject("capture_id", UUID.class), rs.getBigDecimal("amount"),
                rs.getString("currency"), rs.getObject("correlation_id", UUID.class)), token,
                rs.getInt("attempts"),rs.getString("provider")), merchant,merchant,operation,token).stream().findFirst();
    }

    // A customer viewing Stripe Checkout is not a failed reconciliation attempt.
    public void waitForBuyer(Work work) {
        db.update("""
                update operations set claim=null,attempts=1,next_attempt=now()+interval '5 seconds'
                where merchant_id=? and operation_id=? and claim=? and state='UNKNOWN' and external_id is not null
                """,work.operation().merchantId(),work.operation().operationId(),work.claim());
    }

    @Transactional
    public void finish(Work work, String result, long delay) {
        Operation op = work.operation();
        if ("REFUND".equals(op.kind())) lockCapture(op);
        if (db.update("""
                update operations set state=?,claim=null,
                    checkout_url=case when ?='UNKNOWN' then checkout_url else null end,
                    next_attempt=now()+? * interval '1 second'
                where merchant_id=? and operation_id=? and claim=? and state='UNKNOWN'
                """, result, result, delay, op.merchantId(), op.operationId(), work.claim()) == 0) return;
        if ("UNKNOWN".equals(result)) return;
        BigDecimal refunded = db.queryForObject("""
                select coalesce(sum(amount),0) from operations where merchant_id=? and capture_id=?
                and kind='REFUND' and state='SUCCEEDED'
                """, BigDecimal.class, op.merchantId(), op.captureId());
        UUID event = UUID.randomUUID();
        db.update("insert into event_outbox(event_id,correlation_id,payload,target) values (?,?,?,'orders')",
                event, op.correlationId(), json.writeValueAsString(
                      new Outcome(event, "payment.outcome.v1", op, result, refunded)));
    }
}
