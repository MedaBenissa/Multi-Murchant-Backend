package com.platform.name.Domain.Integration.ErpNext.RR;

import java.time.Instant;
import java.util.List;

public record ErpNextProductPreviewResponse(
        Long syncJobId,
        int offset,
        int limit,
        Integer nextOffset,
        boolean hasMore,
        Instant fetchedAt,
        List<ErpNextProductPreviewItem> products
) {
}
