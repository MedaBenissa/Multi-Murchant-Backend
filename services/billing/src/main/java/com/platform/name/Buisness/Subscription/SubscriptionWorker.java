package com.platform.name.Buisness.Subscription;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SubscriptionWorker {
    private final MerchantSubscriptionService subscriptions;

    public SubscriptionWorker(MerchantSubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
    }

    @Scheduled(fixedDelayString = "${platform.subscriptions.ezone-reconciliation-delay-ms:30000}")
    public void reconcilePayments() {
        subscriptions.reconcileEzonePayments();
    }

    @Scheduled(fixedDelayString = "${platform.subscriptions.expiry-scan-delay-ms:60000}")
    public void expireSubscriptions() {
        subscriptions.expireDueSubscriptions();
    }
}
