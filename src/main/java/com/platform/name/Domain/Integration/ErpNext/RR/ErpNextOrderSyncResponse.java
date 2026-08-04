package com.platform.name.Domain.Integration.ErpNext.RR;

import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncAction;
import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncStatus;

import java.time.Instant;

public record ErpNextOrderSyncResponse(
        Long orderId,
        String remoteSalesOrderName,
        String remoteDeliveryNoteName,
        String remoteSalesInvoiceName,
        String remotePaymentEntryName,
        ErpNextOrderSyncAction desiredAction,
        ErpNextOrderSyncStatus status,
        int attemptCount,
        Instant lastAttemptAt,
        Instant lastSyncedAt,
        String errorCode,
        String errorMessage
) {
}
