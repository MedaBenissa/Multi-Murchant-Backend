package com.platform.name.Integration.ErpNext.EzonePay;

import com.platform.name.Buisness.Exceptions.Integration.EzonePayIntegrationException;
import com.platform.name.Config.EzonePay.EzonePayIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayWebhookProcessingStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayWebhookEventEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayWebhookEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;

@Service
public class EzonePayWebhookProcessor {
    private static final Logger log = LoggerFactory.getLogger(EzonePayWebhookProcessor.class);

    private final EzonePayWebhookEventRepository eventRepository;
    private final EzonePayPaymentService paymentService;
    private final EzonePayIntegrationProperties properties;
    private final TransactionTemplate transactionTemplate;

    public EzonePayWebhookProcessor(
            EzonePayWebhookEventRepository eventRepository,
            EzonePayPaymentService paymentService,
            EzonePayIntegrationProperties properties,
            PlatformTransactionManager transactionManager
    ) {
        this.eventRepository = eventRepository;
        this.paymentService = paymentService;
        this.properties = properties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Async("ezonePayWebhookExecutor")
    public void processAsync(Long eventId) {
        process(eventId);
    }

    public void process(Long eventId) {
        EventWork work = transactionTemplate.execute(status -> claim(eventId));
        if (work == null) return;
        try {
            paymentService.processPaidEvent(
                    work.connectionId(),
                    work.transactionId(),
                    work.orderReference()
            );
            transactionTemplate.executeWithoutResult(status -> markProcessed(eventId));
        } catch (RuntimeException exception) {
            log.warn("Ezone Pay webhook processing failed for event {}: {}", eventId, exception.getClass().getSimpleName());
            transactionTemplate.executeWithoutResult(status -> markFailed(eventId, exception));
        }
    }

    private EventWork claim(Long eventId) {
        EzonePayWebhookEventEntity event = eventRepository.findByIdForUpdate(eventId).orElse(null);
        if (event == null || event.getStatus() == EzonePayWebhookProcessingStatus.Processed
                || event.getStatus() == EzonePayWebhookProcessingStatus.Rejected
                || event.getAttemptCount() >= properties.getWebhookMaxProcessingAttempts()) return null;
        Instant now = Instant.now();
        if (event.getStatus() == EzonePayWebhookProcessingStatus.Processing
                && event.getNextAttemptAt() != null
                && event.getNextAttemptAt().isAfter(now)) return null;
        event.setStatus(EzonePayWebhookProcessingStatus.Processing);
        event.setAttemptCount(event.getAttemptCount() + 1);
        // This acts as a processing lease. If the process dies after claiming the
        // row, the maintenance worker can safely recover it after the lease.
        event.setNextAttemptAt(now.plus(properties.getWebhookRetryInterval()));
        event.setLastErrorCode(null);
        event.setLastErrorMessage(null);
        return new EventWork(event.getConnectionId(), event.getTransactionId(), event.getOrderReference());
    }

    private void markProcessed(Long eventId) {
        eventRepository.findByIdForUpdate(eventId).ifPresent(event -> {
            event.setStatus(EzonePayWebhookProcessingStatus.Processed);
            event.setProcessedAt(Instant.now());
            event.setRawPayload(null);
            event.setLastErrorCode(null);
            event.setLastErrorMessage(null);
        });
    }

    private void markFailed(Long eventId, RuntimeException exception) {
        eventRepository.findByIdForUpdate(eventId).ifPresent(event -> {
            String errorCode = exception instanceof EzonePayIntegrationException integration
                    ? truncate(integration.getErrorCode(), 100)
                    : "EZONE_PAY_WEBHOOK_PROCESSING_FAILED";
            boolean terminal = event.getAttemptCount() >= properties.getWebhookMaxProcessingAttempts()
                    || terminalFailure(errorCode);
            event.setStatus(terminal
                    ? EzonePayWebhookProcessingStatus.Rejected
                    : EzonePayWebhookProcessingStatus.Failed);
            event.setNextAttemptAt(Instant.now().plus(properties.getWebhookRetryInterval()));
            event.setLastErrorCode(errorCode);
            event.setLastErrorMessage("Ezone Pay webhook processing failed");
            if (terminal) event.setRawPayload(null);
        });
    }

    private boolean terminalFailure(String errorCode) {
        if (errorCode == null) return false;
        return switch (errorCode) {
            case "EZONE_PAY_CONNECTION_MISSING",
                    "EZONE_PAY_PAYMENT_NOT_FOUND",
                    "EZONE_PAY_PAYMENT_MERCHANT_MISMATCH",
                    "EZONE_PAY_AMOUNT_MISMATCH",
                    "EZONE_PAY_INVALID_TRANSACTION",
                    "EZONE_PAY_ORDER_METHOD_MISMATCH",
                    "EZONE_PAY_PAID_CANCELLED_ORDER" -> true;
            default -> false;
        };
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.substring(0, Math.min(value.length(), max));
    }

    private record EventWork(Long connectionId, Long transactionId, String orderReference) {
    }
}
