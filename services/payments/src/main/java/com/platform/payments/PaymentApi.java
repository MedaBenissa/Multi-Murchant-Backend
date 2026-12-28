package com.platform.payments;

import java.util.*;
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
    PaymentApi(Ledger ledger, JdbcTemplate db, ProviderWorker provider) {
        this.ledger=ledger;
        this.db=db;
        this.provider=provider;
    }

    record Command(UUID eventId, String type, Operation operation) {}

    // Resuming only enables a new authoritative lookup. Operators cannot declare a charge paid.
    @PutMapping("/operations/{merchant}/{key}/reconcile")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void reconcile(@PathVariable long merchant,@PathVariable UUID key) {
        if (db.update("""
                update operations set state='UNKNOWN',attempts=1,next_attempt=now()
                where merchant_id=? and operation_id=? and state='REVIEW'
                """,merchant,key)==0) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @PostMapping("/operations")
    ResponseEntity<String> submit(@RequestHeader("Idempotency-Key") String key, @RequestBody Command cmd) {
        if (cmd.eventId() == null || cmd.operation() == null || !"payment.request.v1".equals(cmd.type())
                || !cmd.operation().operationId().toString().equals(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var receipt = ledger.accept(cmd.operation(), cmd.eventId());
        provider.tryNow(cmd.operation().merchantId(),cmd.operation().operationId());
        return ResponseEntity.status(receipt.status()).contentType(MediaType.APPLICATION_JSON).body(receipt.body());
    }

    @GetMapping("/operations/{merchant}/{key}")
    Map<String,Object> status(@PathVariable long merchant,
                              @PathVariable UUID key) {
        return db.queryForList("""
                select operation_id, state, amount,currency,kind,attempts,provider,
                    case when state='UNKNOWN' and provider='stripe' then checkout_url end as checkout_url from operations
                where merchant_id=? and operation_id=?
                """, merchant, key).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/monitor")
    Map<String,Object> monitor() {
        return Map.of("provider", provider.state(), "operations", db.queryForList(
                "select state,count(*),min(created_at) as oldest from operations group by state"),
                "outbox", db.queryForMap("select count(*),min(created_at) as oldest from event_outbox where sent_at is null"));
    }
}
