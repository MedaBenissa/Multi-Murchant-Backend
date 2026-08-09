package com.platform.name.Domain.Product;

import java.math.BigDecimal;
import java.util.List;

/** A purchasable colour variant. Every value is independent from the parent product. */
public record ProductColor(
        String name,
        String hex,
        String sku,
        List<String> imageUrls,
        BigDecimal price,
        BigDecimal unitCost,
        int stockQuantity
) {
}
