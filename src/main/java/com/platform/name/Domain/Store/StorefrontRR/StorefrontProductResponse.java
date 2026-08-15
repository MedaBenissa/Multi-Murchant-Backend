package com.platform.name.Domain.Store.StorefrontRR;


import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Domain.Product.ProductColor;

import java.math.BigDecimal;
import java.util.List;

public record StorefrontProductResponse(
        Long id,
        String slug,
        String name,
        String description,
        BigDecimal price,
        String currency,
        List<String> images,
        String status,
        Integer stockQuantity,
        boolean inStock,
        boolean featured,
        ProductType productType,
        String digitalInstructions,
        String categoryName,
        List<ProductColor> colors
) {
}
