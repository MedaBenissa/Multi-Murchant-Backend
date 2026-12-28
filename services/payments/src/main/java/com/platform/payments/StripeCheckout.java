package com.platform.payments;

import com.platform.shared.PartnerHttp;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Stripe-hosted card checkout. Redirects carry no financial authority. */
@Component
class StripeCheckout {
    private static final String API = "https://api.stripe.com/v1/";
    private final PartnerHttp http;
    private final JdbcTemplate db;
    private final String secret;
    private final String returnUrl;
    private final String mode;

    StripeCheckout(PartnerHttp http, JdbcTemplate db, @Value("${payments.mode:simulator}") String mode,
                   @Value("${stripe.secret:}") String secret,
                   @Value("${store.origin:http://localhost:8080}") String origin) {
        this.http = http;
        this.db = db;
        this.mode = mode;
        this.secret = secret;
        if (!Set.of("stripe","simulator").contains(mode)) throw new IllegalArgumentException("Invalid payment mode");
        if (mode.equals("stripe") && !secret.matches("sk_test_[A-Za-z0-9]+"))
            throw new IllegalArgumentException("Stripe test key required");
        if (!origin.equals("http://localhost:8080")) PartnerHttp.origin(origin);
        this.returnUrl = origin + "/checkout/return";
    }

    boolean enabled() { return "stripe".equals(mode); }

    String process(Ledger.Work work) throws Exception {
        Operation op = work.operation();
        if (!enabled()) return "REVIEW";
        if (!Set.of("EUR","GBP","USD").contains(op.currency())) return "DECLINED";
        boolean refund = op.kind().equals("REFUND");
        String path = refund ? "refunds" : "checkout/sessions";
        var row = db.queryForMap("""
                select o.external_id, extract(epoch from o.created_at)::bigint as started,
                       c.payment_intent as intent from operations o join operations c
                       on c.merchant_id=o.merchant_id and c.operation_id=o.capture_id
                where o.merchant_id=? and o.operation_id=?
                """,op.merchantId(),op.operationId());
        String id = (String)row.get("external_id");
        String intent = (String)row.get("intent");
        long started = (long)row.get("started");
        if (refund && (intent == null || !intent.matches("pi_[a-zA-Z0-9]+"))) return "REVIEW";

        JsonNode object = null;
        if (id != null) {
            object = get(path + "/" + id);
        } else if (work.attempts() > 1) {
            // Recover a lost create response. An empty list alone never proves absence.
            String filter = refund ? "&payment_intent=" + intent : "";
            var list = get(path + "?limit=100&created%5Bgte%5D=" + (started-300) + filter);
            if (!list.path("data").isArray() || list.path("has_more").asBoolean(true)) return "REVIEW";
            for (var candidate : list.path("data")) {
                if (op.operationId().toString().equals(candidate.path("metadata").path("operation").asString(""))) {
                    if (object != null) return "REVIEW";
                    object = candidate;
                }
            }
        }
        if (object == null) {
            long age = Instant.now().getEpochSecond() - started;
            // Keep the entire retry window well within Stripe's 24-hour key lifetime.
            if (age < -60 || age >= 23*3600 || (!refund && age > 1500)) return "REVIEW";
            var fields = form(op, intent, started, returnUrl);
            object = http.request("provider", API + path, Map.of(
                    "Authorization", "Bearer " + secret, "Idempotency-Key", op.operationId().toString(),
                    "Content-Type","application/x-www-form-urlencoded"),fields);
        }
        String remote = object.path("id").asString("");
        if (id != null && !id.equals(remote)) return "REVIEW";
        String result = outcome(op, object, intent);
        if ("REVIEW".equals(result)) return result;
        String link = "WAITING".equals(result) ? object.path("url").asString(null) : null;
        if (link != null && !link.startsWith("https://checkout.stripe.com/")) return "REVIEW";
        int saved = db.update("""
                update operations set external_id=?,payment_intent=?,checkout_url=?
                where merchant_id=? and operation_id=? and claim=? and state='UNKNOWN'
                """,remote,object.path("payment_intent").asString(null),link,
                op.merchantId(),op.operationId(),work.claim());
        return saved == 1 ? result : "UNKNOWN";
    }

    private JsonNode get(String path) throws Exception {
        return http.request("provider", API + path, Map.of("Authorization","Bearer " + secret),null);
    }

    static String form(Operation op, String intent, long started, String returnUrl) {
        var fields = new TreeMap<String,String>();
        String cents = op.amount().movePointRight(2).toBigIntegerExact().toString();
        fields.put("metadata[operation]",op.operationId().toString());
        fields.put("metadata[merchant]",Long.toString(op.merchantId()));
        if ("REFUND".equals(op.kind())) {
            fields.put("payment_intent",intent);
            fields.put("amount",cents);
        } else {
            fields.put("mode","payment");
            fields.put("payment_method_types[0]","card");
            fields.put("success_url",returnUrl);
            fields.put("cancel_url",returnUrl);
            fields.put("expires_at",Long.toString(started+3600));
            fields.put("line_items[0][price_data][unit_amount]",cents);
            fields.put("line_items[0][price_data][currency]",op.currency().toLowerCase(Locale.ROOT));
            fields.put("line_items[0][price_data][product_data][name]","Order " + op.subjectId());
            fields.put("line_items[0][quantity]","1");
        }
        var encoded = new StringJoiner("&");
        fields.forEach((k,v) -> encoded.add(URLEncoder.encode(k,StandardCharsets.UTF_8) + "=" +
                URLEncoder.encode(v,StandardCharsets.UTF_8)));
        return encoded.toString();
    }

    static String outcome(Operation op, JsonNode obj, String intent) {
        boolean refund = "REFUND".equals(op.kind());
        var meta = obj.path("metadata");
        var amount = obj.path(refund ? "amount" : "amount_total");
        if (!obj.path("livemode").isBoolean() || obj.path("livemode").asBoolean()
                || !obj.path("id").asString("").matches(refund ? "re_[A-Za-z0-9]+" : "cs_test_[A-Za-z0-9]+")
                || !op.operationId().toString().equals(meta.path("operation").asString(""))
                || !Long.toString(op.merchantId()).equals(meta.path("merchant").asString(""))
                || !op.currency().equalsIgnoreCase(obj.path("currency").asString(""))
                || !amount.isIntegralNumber() || amount.decimalValue().compareTo(op.amount().movePointRight(2)) != 0)
            return "REVIEW";
        String status = obj.path("status").asString("");
        String pi = obj.path("payment_intent").asString("");
        if (refund) {
            if (!pi.equals(intent)) return "REVIEW";
            return switch (status) {
                case "succeeded" -> "SUCCEEDED";
                case "failed", "canceled" -> "DECLINED";
                default -> "UNKNOWN";
            };
        }
        String payment = obj.path("payment_status").asString("");
        if ("complete".equals(status) && "paid".equals(payment) && pi.matches("pi_[A-Za-z0-9]+"))
            return "SUCCEEDED";
        if ("expired".equals(status) && "unpaid".equals(payment)) return "DECLINED";
        return "open".equals(status) && "unpaid".equals(payment) ? "WAITING" : "UNKNOWN";
    }
}
