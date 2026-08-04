package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionStatus;

import java.time.Instant;

public record DarbAssabilConnectionResponse(
        Long id,
        Long merchantId,
        String baseUrl,
        String accountId,
        String apiVersion,
        DarbAssabilConnectionStatus status,
        Instant lastVerifiedAt,
        String lastErrorCode,
        String lastErrorMessage,
        Instant createdAt,
        Instant updatedAt
) {
}
