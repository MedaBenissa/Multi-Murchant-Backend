package com.platform.payments;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/internal/v1")
class PaymentApi {
    private final Ledger ledger;
    private final JdbcTemplate db;
    private final ProviderWorker provider;
    private final String token;

    PaymentApi(Ledger ledger, JdbcTemplate db, ProviderWorker provider, @Value("${PAYMENT_TOKEN}") String token) {
        if (token.length() < 32) throw new IllegalStateException("Payment service credential required");
        this.ledger = ledger;
        this.db = db;
        this.provider = provider;
        this.token = token;
    }

    record Command(UUID eventId, String type, Operation operation) {}

    private void authorize(String auth) {
        if (!MessageDigest.isEqual(("Bearer " + token).getBytes(StandardCharsets.UTF_8),
                auth.getBytes(StandardCharsets.UTF_8))) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    @PostMapping("/operations")
    ResponseEntity<String> submit(@RequestHeader("Authorization") String auth,
                                  @RequestHeader("Idempotency-Key") String key, @RequestBody Command cmd) {
        authorize(auth);
        if (cmd.eventId() == null || cmd.operation() == null || !"payment.request.v1".equals(cmd.type())
                || !cmd.operation().operationId().toString().equals(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var receipt = ledger.accept(cmd.operation(), cmd.eventId());
        return ResponseEntity.status(receipt.status()).contentType(MediaType.APPLICATION_JSON).body(receipt.body());
    }

    @GetMapping("/operations/{merchant}/{key}")
    Map<String,Object> status(@RequestHeader("Authorization") String auth, @PathVariable long merchant,
                              @PathVariable UUID key) {
        authorize(auth);
        return db.queryForList("""
                select operation_id, state, amount,currency,kind,attempts from operations
                where merchant_id=? and operation_id=?
                """, merchant, key).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/monitor")
    Map<String,Object> monitor(@RequestHeader("Authorization") String auth) {
        authorize(auth);
        return Map.of("provider", provider.state(), "operations", db.queryForList(
                "select state,count(*),min(created_at) as oldest from operations group by state"),
                "outbox", db.queryForMap("select count(*),min(created_at) as oldest from payment_outbox where sent_at is null"));
    }
}
