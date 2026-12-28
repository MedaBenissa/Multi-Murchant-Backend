package com.platform.orders;

import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.*;

@RestController
class Storefront {
    private static final String STORE = "/api/public/storefronts/{slug}";
    private final MerchantClient merchants;
    private final InventoryClient inventory;
    private final PaymentClient payments;
    private final CheckoutApi checkout;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    Storefront(MerchantClient merchants, InventoryClient inventory, PaymentClient payments,
               CheckoutApi checkout, JdbcTemplate db, ObjectMapper json) {
        this.merchants=merchants;
        this.inventory=inventory;
        this.payments=payments;
        this.checkout=checkout;
        this.db=db;
        this.json=json;
    }

    record Address(String name,String phone,String city,String area,String address) {
        void validate() {
            for (String value : new String[]{name,phone,city,area,address})
                if (value==null || value.isBlank() || value.length()>100 || value.chars().anyMatch(Character::isISOControl))
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
    record Request(List<CheckoutApi.Line> items,Address delivery) {}

    private JsonNode shop(String slug,UUID id) {
        if (!slug.matches("[a-z0-9-]{2,64}")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        ServiceHttp.Reply reply;
        try { reply=merchants.shop(slug,id); }
        catch (Exception e) { throw unavailable(e); }
        if (reply.code()!=200) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return reply.body();
    }

    @GetMapping(STORE)
    Map<String,Object> show(@PathVariable String slug) {
        UUID id=UUID.randomUUID();
        var shop=shop(slug,id);
        long merchant=shop.path("id").asLong();
        var products=new ArrayList<Map<String,Object>>();
        try {
            var reply=inventory.products(merchant,id);
            if (reply.code()!=200) throw new IllegalStateException();
            for (var p : reply.body()) {
                long sku=p.path("id").asLong();
                int stock=p.path("stock").asInt();
                products.add(Map.of("id",sku,"slug","product-"+sku,"name",p.path("name").asString(),
                        "price",p.path("price").decimalValue(),"currency",shop.path("currency").asString(),
                        "stockQuantity",stock,"inStock",stock>0,"status","Active","productType","Physical","featured",true));
            }
        } catch (Exception e) { throw unavailable(e); }
        return Map.of("merchant",shop,"pages",List.of(),"products",products,
                "storefront",Map.of("id",merchant,"merchantId",merchant,"status","Published","setupStatus","Ready"));
    }

    @PostMapping(STORE+"/orders")
    ResponseEntity<String> submit(@PathVariable String slug, @RequestHeader("Idempotency-Key") String key,
                                  @RequestHeader("X-Checkout-Token") String token, @RequestBody Request order) {
        UUID id=CheckoutApi.uuid(key);
        String digest=tokenHash(token,id);
        if (order.delivery()==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        order.delivery().validate();
        // Replays must still work when the shop service goes offline after submission.
        long merchant=db.queryForList("select merchant_id from checkouts where request_key=? and shop_slug=? and token_hash=?",
                Long.class,id,slug,digest).stream().findFirst().orElseGet(() -> shop(slug,id).path("id").asLong());
        return checkout.place(key,new CheckoutApi.Basket(merchant,order.items()),slug,digest,
                json.writeValueAsString(order.delivery()));
    }

    @GetMapping(STORE+"/orders/{key}")
    ResponseEntity<Map<String,Object>> status(@PathVariable String slug,@PathVariable UUID key,
                                               @RequestHeader("X-Checkout-Token") String token) {
        var row=db.queryForList("""
                select id,state,amount,currency,merchant_id from checkouts
                where request_key=? and shop_slug=? and token_hash=?
                """,key,slug,tokenHash(token,key)).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        long merchant=(long)row.remove("merchant_id");
        if ("PAYMENT_PENDING".equals(row.get("state"))) {
            try {
                var response=payments.lookup(merchant,key);
                if (response.code()==200 && response.body().path("checkout_url").isString())
                    row.put("checkoutUrl",response.body().path("checkout_url").asString());
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                // The local pending state remains authoritative during a Payments outage.
            }
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(row);
    }

    @GetMapping("/internal/v1/delivery/{merchant}/{order}")
    JsonNode delivery(@PathVariable long merchant,@PathVariable long order) {
        var value=db.queryForList("""
                select delivery from checkouts where id=? and merchant_id=? and state='CONFIRMED' and delivery is not null
                """,String.class,order,merchant).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return json.readTree(value);
    }

    static String tokenHash(String token,UUID id) {
        var secret=CheckoutApi.uuid(token);
        if (secret.version()!=4 || secret.equals(id)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return CheckoutApi.hash(token);
    }

    private static ResponseStatusException unavailable(Exception e) {
        if (e instanceof InterruptedException) Thread.currentThread().interrupt();
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
