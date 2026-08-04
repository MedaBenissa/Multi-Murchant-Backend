package com.platform.name.Domain.Integration.ErpNext.RR;

import java.time.Instant;

public record ImportErpNextProductsResponse(
        long syncJobId,
        int processedCount,
        int createdCount,
        int updatedCount,
        int conflictCount,
        Instant completedAt
) {
}
