package com.platform.payments;

import java.net.URI;
import java.net.http.*;
import com.platform.shared.Resilience;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
class ProviderWorker {
    private final Ledger ledger;
    private final StripeCheckout stripe;
    private final ObjectMapper json;
    private final String base;
    private final String token;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
    private final CircuitBreaker breaker;
    private static final Logger log = LoggerFactory.getLogger(ProviderWorker.class);

    ProviderWorker(StripeCheckout stripe, CircuitBreakerRegistry registry, Ledger ledger, ObjectMapper json, @Value("${PROVIDER_URL}") String base,
                   @Value("${PROVIDER_TOKEN}") String token) {
        this.breaker = registry.circuitBreaker("provider");
        this.ledger = ledger;
        this.stripe = stripe;
        this.json = json;
        this.base = base;
        if (token.length() < 32) throw new IllegalStateException("Provider credential required");
        this.token = token;
    }

    String state() { return breaker.getState().name(); }

    @Scheduled(fixedDelay = 300)
    public void run() {
        ledger.claim().ifPresent(this::process);
    }

    void tryNow(long merchant, UUID id) {
        ledger.claim(merchant,id).ifPresent(this::process);
    }

    private void process(Ledger.Work work) {
        String result = "UNKNOWN";
        try (var ignored = MDC.putCloseable("correlationId", work.operation().correlationId().toString())) {
            try {
                if ("stripe".equals(work.provider())) result = stripe.process(work);
                else if (stripe.enabled()) result = "REVIEW";
                else if (work.attempts() == 1) result = call(work.operation(), false);
                else {
                    // Only the fake's durable, authoritative ABSENT permits resubmission.
                    String lookup = call(work.operation(), true);
                    result = "ABSENT".equals(lookup) ? call(work.operation(), false) : lookup;
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception unavailable) {
                log.warn("Provider response unresolved for {}", work.operation().operationId());
            }
            // An open hosted session is healthy and may last an hour.
            if ("WAITING".equals(result)) {
                ledger.finish(work, "UNKNOWN", 5);
                return;
            }
            if ("UNKNOWN".equals(result) && work.attempts() >= 12) result = "REVIEW";
            ledger.finish(work, result, Resilience.delay(work.attempts()));
            log.info("Operation {} result {}", work.operation().operationId(), result);
        }
    }

    private String call(Operation op, boolean lookup) throws Exception {
        if (!breaker.tryAcquirePermission()) return "UNKNOWN";
        long started = System.nanoTime();
        boolean healthy = false;
        try {
            var request = HttpRequest.newBuilder(URI.create(base + "/v1/" + op.merchantId() + "/" + op.operationId()))
                    .timeout(Duration.ofSeconds(2)).header("Authorization", "Bearer " + token)
                    .header("X-Correlation-Id", op.correlationId().toString())
                    .header("Idempotency-Key", op.operationId().toString());
            if (!lookup) request.header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(op)));
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return "UNKNOWN";
            var root = json.readTree(response.body());
            String state = root.path("state").asString("");
            if (lookup && "ABSENT".equals(state)) {
                healthy = true;
                return state;
            }
            if (!op.equals(json.treeToValue(root.path("operation"), Operation.class))) return "REVIEW";
            healthy = true;
            return switch (state) {
                case "SUCCEEDED", "DECLINED" -> state;
                default -> "UNKNOWN";
            };
        } finally {
            if (healthy) breaker.onSuccess(System.nanoTime()-started,TimeUnit.NANOSECONDS);
            else breaker.onError(System.nanoTime()-started,TimeUnit.NANOSECONDS,new IllegalStateException("Unresolved response"));
        }
    }
}
