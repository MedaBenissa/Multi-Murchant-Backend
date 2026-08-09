package com.platform.name.Domain.Integration.ErpNext.EzonePay.RR;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayConnectionStatus;

import java.time.Instant;
import java.util.List;

public record EzonePayConnectionResponse(
        boolean connected,
        boolean checkoutReady,
        EzonePayConnectionStatus status,
        String apiKeyPrefix,
        boolean webhookActive,
        String webhookCallbackUrl,
        List<EzonePayPaymentMethodResponse> paymentMethods,
        List<Integer> excludedPaymentMethodIds,
        Instant lastVerifiedAt,
        Instant lastReconciledAt,
        String lastErrorCode,
        String lastErrorMessage
) {
}
