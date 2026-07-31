package com.platform.name.Buisness.Store;

import com.platform.name.Domain.Store.StorefrontLayoutPreset;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class StorefrontPagePresetFactory {

    public Map<String, Object> createHomePageContent(
            StorefrontLayoutPreset layoutPreset
    ) {
        if (layoutPreset == null) {
            throw new IllegalArgumentException(
                    "Storefront layout preset is required"
            );
        }

        return switch (layoutPreset) {
            case ProductFocused ->
                    createProductFocusedHome();

            case BrandFocused ->
                    createBrandFocusedHome();

            case Minimal ->
                    createMinimalHome();
        };
    }

    private Map<String, Object>
    createProductFocusedHome() {
        List<Map<String, Object>> sections =
                new ArrayList<>();

        sections.add(
                createHero(
                        "split",
                        "Discover products you'll love",
                        "Browse our latest products and find the right choice for you."
                )
        );

        sections.add(
                createAutomaticProductSection(
                        "Featured products",
                        "Newest",
                        8,
                        "grid"
                )
        );

        sections.add(
                createBenefitsSection()
        );

        return createPage(sections);
    }

    private Map<String, Object>
    createBrandFocusedHome() {
        List<Map<String, Object>> sections =
                new ArrayList<>();

        sections.add(
                createHero(
                        "full-image",
                        "Welcome to our store",
                        "Quality products selected for our customers."
                )
        );

        sections.add(
                createImageTextSection()
        );

        sections.add(
                createAutomaticProductSection(
                        "Explore our products",
                        "Newest",
                        8,
                        "editorial"
                )
        );

        sections.add(
                createBenefitsSection()
        );

        return createPage(sections);
    }

    private Map<String, Object>
    createMinimalHome() {
        List<Map<String, Object>> sections =
                new ArrayList<>();

        sections.add(
                createHero(
                        "centered",
                        "Simple shopping, great products",
                        "Explore our newest products."
                )
        );

        sections.add(
                createAutomaticProductSection(
                        "Latest products",
                        "Newest",
                        6,
                        "minimal-grid"
                )
        );

        return createPage(sections);
    }

    private Map<String, Object> createPage(
            List<Map<String, Object>> sections
    ) {
        Map<String, Object> page =
                new LinkedHashMap<>();

        page.put("sections", sections);

        return page;
    }

    private Map<String, Object> createHero(
            String variant,
            String title,
            String description
    ) {
        Map<String, Object> settings =
                new LinkedHashMap<>();

        settings.put("variant", variant);
        settings.put("title", title);
        settings.put(
                "description",
                description
        );
        settings.put(
                "buttonText",
                "Shop now"
        );
        settings.put(
                "buttonLink",
                "/products"
        );
        settings.put(
                "imageUrl",
                ""
        );

        return createSection(
                "hero",
                "Hero",
                settings
        );
    }

    private Map<String, Object>
    createAutomaticProductSection(
            String title,
            String automaticSource,
            int limit,
            String variant
    ) {
        Map<String, Object> settings =
                new LinkedHashMap<>();

        settings.put("title", title);

        /*
         * Product information is never copied
         * into page JSON. The renderer queries
         * current active merchant products.
         */
        settings.put(
                "source",
                "Automatic"
        );

        settings.put(
                "automaticSource",
                automaticSource
        );

        settings.put("limit", limit);
        settings.put("variant", variant);

        return createSection(
                "featured-products",
                "ProductCollection",
                settings
        );
    }

    private Map<String, Object>
    createBenefitsSection() {
        Map<String, Object> settings =
                new LinkedHashMap<>();

        settings.put(
                "variant",
                "icons"
        );

        settings.put(
                "showSecureCheckout",
                true
        );

        settings.put(
                "showDelivery",
                true
        );

        settings.put(
                "showSupport",
                true
        );

        return createSection(
                "store-benefits",
                "StoreBenefits",
                settings
        );
    }

    private Map<String, Object>
    createImageTextSection() {
        Map<String, Object> settings =
                new LinkedHashMap<>();

        settings.put(
                "title",
                "Our store"
        );

        settings.put(
                "description",
                "Learn more about our products and what makes our store different."
        );

        settings.put(
                "imageUrl",
                ""
        );

        settings.put(
                "imagePosition",
                "left"
        );

        return createSection(
                "brand-story",
                "ImageText",
                settings
        );
    }

    private Map<String, Object> createSection(
            String id,
            String type,
            Map<String, Object> settings
    ) {
        Map<String, Object> section =
                new LinkedHashMap<>();

        section.put("id", id);
        section.put("type", type);
        section.put("enabled", true);
        section.put("settings", settings);

        return section;
    }
}

