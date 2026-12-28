package com.platform.name.Controller;

import com.platform.name.Buisness.Order.*;
import com.platform.name.Buisness.Subscription.MerchantSubscriptionService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

@RestController
@ConditionalOnProperty(name="PAYMENT_BRIDGE_ENABLED",havingValue="true")
class PaymentOutcomeController {
    private final OrderService orders;
    private final MerchantSubscriptionService subscriptions;
    private final String token;

    PaymentOutcomeController(OrderService orders, MerchantSubscriptionService subscriptions, @Value("${OUTCOME_TOKEN}") String token) {
        if (token.length() < 32) throw new IllegalStateException("Outcome service credential required");
        this.orders = orders;
        this.subscriptions = subscriptions;
        this.token = token;
    }

    @PostMapping("/internal/v1/payment-outcomes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@RequestHeader("Authorization") String auth, @RequestBody PaymentBridge.Outcome event) {
        if (!MessageDigest.isEqual(("Bearer " + token).getBytes(StandardCharsets.UTF_8),
                auth.getBytes(StandardCharsets.UTF_8))) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if ("SUBSCRIPTION".equals(event.operation().subject())) subscriptions.recordOutcome(event);
        else orders.recordPaymentOutcome(event);
    }
}
