package com.platform.name.Buisness.Order;

import com.platform.name.Buisness.ProductService.Digital.DigitalProductCodeCipher;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderResponse;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Component
public class PaymentBridge {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final DigitalProductCodeCipher cipher;
    private final boolean enabled;

    public PaymentBridge(JdbcTemplate db, ObjectMapper json, DigitalProductCodeCipher cipher,
                         @Value("${PAYMENT_BRIDGE_ENABLED:false}") boolean enabled) {
        this.db = db;
        this.json = json;
        this.cipher = cipher;
        this.enabled = enabled;
    }

    public boolean enabled() { return enabled; }

    public record Operation(long merchantId, UUID operationId, String kind, String subject, long subjectId,
                            UUID captureId, BigDecimal amount, String currency, UUID correlationId) {}
    public record Outcome(UUID eventId, String type, Operation operation, String state, BigDecimal refunded) {}

    public static UUID uuid(String key) {
        if (key == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try {
            UUID id = UUID.fromString(key);
            if (id.toString().equals(key)) return id;
        } catch (IllegalArgumentException ignored) {}
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected canonical UUID");
    }

    void record(long merchant, String key, PublicOrderResponse response) {
        UUID id = uuid(key);
        boolean online = response.paymentMethod() == PaymentMethod.EzonePay;
        String context = merchant + "/" + key;
        db.update("""
                insert into checkout_receipts(order_id,merchant_id,request_key,response_ciphertext,state)
                values (?,?,?,?,?)
                """, response.id(), merchant, id, cipher.encrypt(json.writeValueAsString(response),context),
                online ? "PENDING" : "LOCAL");
        if (online) {
            if (response.amountDueNow().signum() <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            enqueue(new Operation(merchant,id,"CAPTURE","ORDER",response.id(),id,
                    response.amountDueNow(),response.currency(),id));
        }
    }

    PublicOrderResponse replay(long merchant, String key) {
        var match = db.queryForList("""
                select response_ciphertext from checkout_receipts where merchant_id=? and request_key=?
                """, String.class,merchant,uuid(key));
        if (match.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Pre-migration key");
        return json.readValue(cipher.decrypt(match.getFirst(),merchant + "/" + key),PublicOrderResponse.class);
    }

    public void requestRefund(OrderEntity order, String key, BigDecimal amount) {
        if (!enabled || amount == null || amount.signum() <= 0 || amount.scale() > 2)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        long merchant = order.getMerchantId();
        UUID refund = uuid(key);
        var receipt = db.queryForList("select request_key,state from checkout_receipts where order_id=? for update",
                order.getId());
        if (receipt.isEmpty()) throw conflict();
        UUID capture = (UUID) receipt.getFirst().get("request_key");
        var prior = db.queryForList("select order_id,amount from refund_requests where merchant_id=? and request_key=?",
                merchant,refund);
        if (!prior.isEmpty()) {
            if (!order.getId().equals(prior.getFirst().get("order_id"))
                    || amount.compareTo((BigDecimal)prior.getFirst().get("amount")) != 0) throw conflict();
            return;
        }
        if (!"SUCCEEDED".equals(receipt.getFirst().get("state")) || refund.equals(capture)) throw conflict();
        BigDecimal reserved = db.queryForObject("""
                select coalesce(sum(amount),0) from refund_requests where order_id=? and state <> 'DECLINED'
                """, BigDecimal.class,order.getId());
        if (reserved.add(amount).compareTo(order.getAmountDueNow()) > 0) throw conflict();
        if (db.update("""
                insert into refund_requests(merchant_id,request_key,order_id,amount) values (?,?,?,?)
                on conflict do nothing
                """,merchant,refund,order.getId(),amount) != 1) throw conflict();
        enqueue(new Operation(merchant,refund,"REFUND","ORDER",order.getId(),capture,amount,
                replay(merchant,capture.toString()).currency(),refund));
    }

    public void subscription(long merchant, long billingId, UUID key, BigDecimal amount, String currency) {
        enqueue(new Operation(merchant,key,"CAPTURE","SUBSCRIPTION",billingId,key,amount,currency,key));
    }

    public boolean firstDelivery(UUID id) {
        return db.update("insert into payment_inbox(event_id) values (?) on conflict do nothing",id) == 1;
    }

    private void enqueue(Operation operation) {
        if (db.update("""
                insert into submitted_payment_keys(merchant_id,operation_id) values (?,?) on conflict do nothing
                """,operation.merchantId(),operation.operationId()) != 1) throw conflict();
        UUID event = UUID.randomUUID();
        db.update("insert into payment_outbox(event_id,correlation_id,payload) values (?,?,?)",event,
                operation.correlationId(), json.writeValueAsString(Map.of("eventId",event,
                        "type","payment.request.v1","operation",operation)));
    }

    boolean receive(Outcome outcome, OrderEntity order) {
        Operation op = outcome.operation();
        if (!"payment.outcome.v1".equals(outcome.type()) || !"ORDER".equals(op.subject())
                || !Set.of("SUCCEEDED","DECLINED","REVIEW").contains(outcome.state())
                || order.getPaymentMethod() != PaymentMethod.EzonePay) throw conflict();
        if (!firstDelivery(outcome.eventId()))
            return false;
        var original = replay(op.merchantId(),op.captureId().toString());
        if (original.id() != op.subjectId() || !original.currency().equals(op.currency())) throw conflict();
        if ("CAPTURE".equals(op.kind())) {
            if (!op.captureId().equals(op.operationId()) || original.amountDueNow().compareTo(op.amount()) != 0)
                throw conflict();
            return db.update("update checkout_receipts set state=? where order_id=? and state='PENDING'",
                    outcome.state(),order.getId()) == 1;
        }
        if (!"REFUND".equals(op.kind()) || db.update("""
                update refund_requests set state=? where request_key=? and merchant_id=? and order_id=?
                and amount=? and state='QUEUED'
                """,outcome.state(),op.operationId(),op.merchantId(),order.getId(),op.amount()) != 1) throw conflict();
        db.update("update checkout_receipts set refunded=greatest(refunded,?) where order_id=?",
                outcome.refunded(),order.getId());
        return true;
    }

    private ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT); }
}
