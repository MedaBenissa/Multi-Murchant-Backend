package com.platform.name.Integration.ErpNext;

import java.math.BigDecimal;
import java.time.Instant;

public record ErpNextRemoteProduct(
        String itemCode,
        String itemName,
        String description,
        String itemGroup,
        String stockUom,
        boolean disabled,
        String imageUrl,
        BigDecimal standardRate,
        BigDecimal lastPurchaseRate,
        int availableQuantity,
        Instant modifiedAt
) {
}
