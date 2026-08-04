package com.platform.name.Domain.Integration.ErpNext.RR;

import com.platform.name.Domain.Integration.ErpNext.ErpNextConnectionStatus;

import java.time.Instant;

public record ErpNextConnectionResponse(
        Long id,
        Long merchantId,
        String baseUrl,
        ErpNextConnectionStatus status,
        String connectedUserEmail,
        String connectedUserName,
        String selectedCompany,
        String selectedWarehouse,
        String selectedPaymentMode,
        String selectedReceivingAccount,
        Instant accessTokenExpiresAt,
        Instant lastVerifiedAt,
        Instant lastSyncAt,
        Instant createdAt,
        Instant updatedAt
) {
}
