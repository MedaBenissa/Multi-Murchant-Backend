package com.platform.name.Integration.ErpNext.EzonePay;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.*;

class EzonePayMaintenanceWorkerTests {
    private final EzonePayWebhookService webhooks = mock(EzonePayWebhookService.class);
    private final EzonePayWebhookProcessor processor = mock(EzonePayWebhookProcessor.class);
    private final EzonePayPaymentService payments = mock(EzonePayPaymentService.class);
    private final EzonePayMaintenanceWorker worker = new EzonePayMaintenanceWorker(webhooks, processor, payments);

    @Test
    void dispatchesOnlyRetryableEvents() {
        when(webhooks.retryableEventIds()).thenReturn(List.of(11L, 42L));
        worker.retryWebhooks();
        verify(processor).processAsync(11L);
        verify(processor).processAsync(42L);
        verifyNoMoreInteractions(processor);
        verifyNoInteractions(payments);
    }

    @Test
    void providerOutageDoesNotPreventTheNextReconciliation() {
        when(payments.reconcilePendingBatch()).thenThrow(new IllegalStateException("offline")).thenReturn(null);
        assertDoesNotThrow(worker::reconcilePayments);
        worker.reconcilePayments();
        verify(payments, times(2)).reconcilePendingBatch();
    }
}
