package com.platform.orders;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1")
class CheckoutApi {
    record Line(long productId,int quantity) {}
    record Basket(long merchantId,List<Line> items) {}
    record Refund(BigDecimal amount) {}
    record Receipt(long id,UUID operationId,String state) {}

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Saga saga;
    private final CircuitBreakerRegistry breakers;

    CheckoutApi(JdbcTemplate db,ObjectMapper json,Saga saga,CircuitBreakerRegistry breakers) {
        this.db=db;
        this.json=json;
        this.saga=saga;
        this.breakers=breakers;
    }

    static UUID uuid(String key) {
        try {
            var id=UUID.fromString(key);
            if (id.toString().equals(key)) return id;
        } catch (IllegalArgumentException ignored) {}
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    static String hash(String payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    @PostMapping("/orders")
    ResponseEntity<String> checkout(@RequestHeader("Idempotency-Key") String key, @RequestBody Basket basket) {
        return place(key,basket,null,null,null);
    }

    ResponseEntity<String> place(String key, Basket basket, String slug, String tokenHash, String delivery) {
        if (basket.merchantId<=0 || basket.items==null || basket.items.isEmpty() || basket.items.size()>50)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        Map<Long,Integer> totals=new HashMap<>();
        for (var item:basket.items)
            if (item==null || item.productId<=0 || item.quantity<=0 || item.quantity>1000
                    || totals.merge(item.productId,item.quantity,Integer::sum)>1000)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID id=uuid(key);
        String payload=json.writeValueAsString(basket);
        String fingerprint=slug==null ? hash("order/"+payload)
                : hash("shop/"+slug+"/"+tokenHash+"/"+payload+"/"+delivery);
        db.update("""
                insert into checkouts(request_key,request_hash,merchant_id,capture_key,basket,state,shop_slug,token_hash,delivery)
                values (?,?,?,?,?,'PENDING',?,?,?) on conflict (request_key) do nothing
                """,id,fingerprint,basket.merchantId,id,payload,slug,tokenHash,delivery);
        return respond(id,fingerprint);
    }

    @PostMapping("/orders/{order}/refunds")
    ResponseEntity<String> refund(@PathVariable long order,@RequestHeader("Idempotency-Key") String key,
                                  @RequestBody Refund refund) {
        if (refund.amount==null || refund.amount.scale()>2 || refund.amount.signum()<=0
                || refund.amount.precision()-refund.amount.scale()>17)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID id=uuid(key);
        String fingerprint=hash("refund/"+order+"/"+refund.amount.setScale(2));
        db.update("""
                insert into checkouts(request_key,request_hash,original_order,merchant_id,capture_key,
                    basket,state,amount,currency)
                select ?,?,id,merchant_id,request_key,'[]','PAYMENT_PENDING',?,currency
                from checkouts where id=? and state='CONFIRMED' and request_key<>?
                on conflict (request_key) do nothing
                """,id,fingerprint,refund.amount,order,id);
        return respond(id,fingerprint);
    }

    private ResponseEntity<String> respond(UUID id, String hash) {
        var row=db.queryForList("select * from checkouts where request_key=?",id).stream()
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        if (!hash.equals(row.get("request_hash"))) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (row.get("response")==null) {
            saga.advance(id);
            var current=db.queryForMap("select id,state from checkouts where request_key=?",id);
            String state=(String)current.get("state");
            int status=switch (state) {
                case "CONFIRMED","REFUNDED" -> 201;
                case "CANCELLED","REFUND_DECLINED" -> 409;
                default -> 202;
            };
            // The first committed response wins even when callers race or one disconnects.
            db.update("update checkouts set response=?,http_status=? where request_key=? and response is null",
                    json.writeValueAsString(new Receipt((long)current.get("id"),id,state)),status,id);
            row=db.queryForMap("select response,http_status from checkouts where request_key=?",id);
        }
        return ResponseEntity.status((int)row.get("http_status")).contentType(MediaType.APPLICATION_JSON)
                .body((String)row.get("response"));
    }

    @GetMapping("/operations/{key}")
    Map<String,Object> status(@PathVariable UUID key) {
        return db.queryForList("""
                select id,request_key,merchant_id,original_order,state,amount,currency,attempts,updated_at
                from checkouts where request_key=?
                """,key).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/sagas")
    Map<String,Object> sagas() {
        Map<String,String> states = new TreeMap<>();
        for (String name : List.of("merchants", "catalog", "payments"))
            states.put(name, breakers.circuitBreaker(name).getState().name());
        return Map.of("dependencies",states,"pending",db.queryForList("""
                select request_key,state,attempts,due,updated_at from checkouts
                where due is not null order by updated_at limit 100
                """));
    }
}
