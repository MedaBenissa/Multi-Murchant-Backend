package com.platform.name.Domain.Store.Public;

import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Domain.Product.ProductColor;
import com.platform.name.Domain.Store.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record PublicStorefrontResponse(
        Merchant merchant,
        StorefrontData storefront,
        List<Page> pages,
        List<Product> products
) {

    public record Merchant(
            Long id,
            String name,
            String slug
    ) {
    }

    public record StorefrontData(
            Long id,
            Long merchantId,
            StorefrontStatus status,
            StorefrontSetupStatus setupStatus,
            StorefrontLayoutPreset layoutPreset,
            StorefrontThemePreset themePreset,
            Map<String, Object> draftThemeSettings,
            Map<String, Object> publishedThemeSettings,
            Integer schemaVersion,
            Instant setupCompletedAt,
            Instant publishedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record Page(
            Long id,
            Long storefrontId,
            StorefrontPageType pageType,
            String slug,
            String title,
            Map<String, Object> draftContent,
            Map<String, Object> publishedContent,
            Integer schemaVersion,
            Instant publishedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record Product(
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
            String categoryName,
            List<ProductColor> colors
    ) {
    }
}
