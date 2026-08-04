package com.platform.name.Domain.Integration.ErpNext.RR;

import java.math.BigDecimal;
import java.time.Instant;

public record ErpNextProductPreviewItem(
        String itemCode,
        String itemName,
        String description,
        String itemGroup,
        String stockUom,
        String imageUrl,
        BigDecimal standardRate,
        BigDecimal unitCost,
        int availableQuantity,
        Instant modifiedAt
) {
}
