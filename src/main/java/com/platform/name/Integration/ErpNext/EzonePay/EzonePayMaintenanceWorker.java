package com.platform.name.Integration.ErpNext.EzonePay;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EzonePayMaintenanceWorker {
    private static final Logger log = LoggerFactory.getLogger(EzonePayMaintenanceWorker.class);

    private final EzonePayWebhookService webhookService;
    private final EzonePayWebhookProcessor webhookProcessor;
    private final EzonePayPaymentService paymentService;

    public EzonePayMaintenanceWorker(
            EzonePayWebhookService webhookService,
            EzonePayWebhookProcessor webhookProcessor,
            EzonePayPaymentService paymentService
    ) {
        this.webhookService = webhookService;
        this.webhookProcessor = webhookProcessor;
        this.paymentService = paymentService;
    }

    @Scheduled(fixedDelayString = "${platform.integrations.ezone-pay.webhook-retry-delay-ms:120000}")
    public void retryWebhooks() {
        for (Long eventId : webhookService.retryableEventIds()) {
            webhookProcessor.processAsync(eventId);
        }
    }

    @Scheduled(fixedDelayString = "${platform.integrations.ezone-pay.reconciliation-delay-ms:300000}")
    public void reconcilePayments() {
        try {
            paymentService.reconcilePendingBatch();
        } catch (RuntimeException exception) {
            log.warn("Ezone Pay reconciliation batch failed: {}", exception.getClass().getSimpleName());
        }
    }
}
