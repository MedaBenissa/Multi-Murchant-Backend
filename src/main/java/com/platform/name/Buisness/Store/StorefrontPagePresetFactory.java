package com.platform.name.Buisness.Store;

import com.platform.name.Domain.Store.StorefrontLayoutPreset;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class StorefrontPagePresetFactory {

    public Map<String, Object> createHomePageContent(StorefrontLayoutPreset layoutPreset) {
        if (layoutPreset == null) {
            throw new IllegalArgumentException("Storefront layout preset is required");
        }

        return switch (layoutPreset) {
            case ProductFocused -> createProductFocusedHome();
            case BrandFocused -> createBrandFocusedHome();
            case Minimal -> createMinimalHome();
        };
    }

    private Map<String, Object> createProductFocusedHome() {
        List<Map<String, Object>> sections = new ArrayList<>();

        sections.add(section("hero-product", "Hero",
                "eyebrow", "The new collection",
                "title", "Products that earn their place in your everyday.",
                "description", "Discover considered essentials, fresh arrivals and customer favourites selected by our team.",
                "primaryButtonText", "Shop new arrivals",
                "primaryButtonLink", "/products?sort=newest",
                "secondaryButtonText", "Explore all products",
                "secondaryButtonLink", "/products",
                "imageUrl", "https://images.unsplash.com/photo-1441986300917-64674bd600d8?auto=format&fit=crop&w=1600&q=85",
                "imageAlt", "Curated modern retail collection",
                "badgeText", "Just landed",
                "variant", "split"));

        sections.add(section("categories-product", "CategoryShowcase",
                "title", "Shop by mood",
                "description", "Three fast ways to discover the collection that suits you.",
                "firstTitle", "New arrivals",
                "firstImageUrl", "https://images.unsplash.com/photo-1521572163474-6864f9cf17ab?auto=format&fit=crop&w=900&q=82",
                "firstLink", "/products?sort=newest",
                "secondTitle", "Everyday essentials",
                "secondImageUrl", "https://images.unsplash.com/photo-1523275335684-37898b6baf30?auto=format&fit=crop&w=900&q=82",
                "secondLink", "/products?collection=essentials",
                "thirdTitle", "Accessories",
                "thirdImageUrl", "https://images.unsplash.com/photo-1553062407-98eeb64c6a62?auto=format&fit=crop&w=900&q=82",
                "thirdLink", "/products?category=accessories"));

        sections.add(section("products-featured", "ProductCollection",
                "eyebrow", "Customer favourites",
                "title", "The pieces everyone is talking about",
                "description", "Current favourites, available to add directly from the collection.",
                "source", "Featured",
                "limit", 8,
                "columns", 4,
                "showFilters", true,
                "showQuickAdd", true,
                "cardStyle", "floating"));

        sections.add(section("editorial-product", "EditorialBanner",
                "eyebrow", "Built for real life",
                "title", "Good design should feel effortless from the first use.",
                "description", "Explore versatile pieces chosen for comfort, quality and lasting relevance.",
                "buttonText", "Read our approach",
                "buttonLink", "/about",
                "imageUrl", "https://images.unsplash.com/photo-1490481651871-ab68de25d43d?auto=format&fit=crop&w=1500&q=85",
                "imageAlt", "Editorial lifestyle collection",
                "imagePosition", "right"));

        sections.add(benefitsSection(
                "benefits-main",
                "Shopping, without the friction",
                "Protected checkout",
                "Fast, tracked delivery",
                "Human customer support",
                "Straightforward returns"));

        sections.add(testimonialsSection(
                "testimonials-main",
                "Loved by customers",
                "The kind of experience people come back for.",
                "The website made it easy to find exactly what I needed, and the product felt even better in person.",
                "Maya — verified customer",
                "Beautiful presentation, quick delivery and genuinely helpful support. Everything felt considered.",
                "Daniel — repeat customer",
                "A rare store where the quality of the experience matches the quality of the products.",
                "Noor — verified customer"));

        sections.add(newsletterSection());
        return page(sections);
    }

    private Map<String, Object> createBrandFocusedHome() {
        List<Map<String, Object>> sections = new ArrayList<>();

        sections.add(section("hero-brand", "Hero",
                "eyebrow", "Made with intention",
                "title", "A distinctive point of view, shaped into objects you can live with.",
                "description", "Discover a collection where thoughtful materials, purposeful details and modern character come together.",
                "primaryButtonText", "Explore the collection",
                "primaryButtonLink", "/products",
                "secondaryButtonText", "Our story",
                "secondaryButtonLink", "/about",
                "imageUrl", "https://images.unsplash.com/photo-1494438639946-1ebd1d20bf85?auto=format&fit=crop&w=1800&q=88",
                "imageAlt", "Premium lifestyle brand interior",
                "badgeText", "Our world",
                "variant", "full-image"));

        sections.add(section("brand-story", "BrandStory",
                "eyebrow", "Why we exist",
                "title", "We believe the things around you should be useful, beautiful and made to last.",
                "description", "Our collection is built slowly and selected deliberately. We favour enduring design, honest materials and products that continue to feel relevant long after the first impression.",
                "statOneValue", "Curated",
                "statOneLabel", "Every product is selected",
                "statTwoValue", "Human",
                "statTwoLabel", "Support from real people",
                "imageUrl", "https://images.unsplash.com/photo-1497366811353-6870744d04b2?auto=format&fit=crop&w=1400&q=85",
                "imageAlt", "Creative studio and brand workspace"));

        sections.add(section("products-brand", "ProductCollection",
                "eyebrow", "The current edit",
                "title", "Selected for this moment",
                "description", "An editorial selection of pieces that express the character of the brand.",
                "source", "Featured",
                "limit", 6,
                "columns", 3,
                "showFilters", false,
                "showQuickAdd", true,
                "cardStyle", "editorial"));

        sections.add(section("editorial-brand", "EditorialBanner",
                "eyebrow", "Behind the collection",
                "title", "A slower process creates a more meaningful result.",
                "description", "From the first idea to the final selection, every decision is made with purpose.",
                "buttonText", "Discover the process",
                "buttonLink", "/about",
                "imageUrl", "https://images.unsplash.com/photo-1497215842964-222b430dc094?auto=format&fit=crop&w=1500&q=85",
                "imageAlt", "Creative team working in a design studio",
                "imagePosition", "left"));

        sections.add(testimonialsSection(
                "testimonials-brand",
                "Customer notes",
                "Objects people enjoy owning. Service they remember.",
                "It feels less like shopping and more like discovering something genuinely special.",
                "Amelia — verified customer",
                "The storytelling drew me in, but the quality is what made me return.",
                "Sam — repeat customer",
                "Every detail, from the site to the packaging, feels like it belongs to the same thoughtful world.",
                "Leila — verified customer"));

        sections.add(benefitsSection(
                "benefits-brand",
                "Care at every step",
                "Secure, private payment",
                "Considered packaging",
                "Personal support",
                "Simple returns"));

        sections.add(newsletterSection());
        return page(sections);
    }

    private Map<String, Object> createMinimalHome() {
        List<Map<String, Object>> sections = new ArrayList<>();

        sections.add(section("hero-minimal", "Hero",
                "eyebrow", "Edition 01",
                "title", "Fewer things. Better choices.",
                "description", "A focused collection of useful, enduring products chosen for their clarity and quality.",
                "primaryButtonText", "View the collection",
                "primaryButtonLink", "/products",
                "secondaryButtonText", "About us",
                "secondaryButtonLink", "/about",
                "imageUrl", "https://images.unsplash.com/photo-1524758631624-e2822e304c36?auto=format&fit=crop&w=1700&q=86",
                "imageAlt", "Minimal modern product environment",
                "badgeText", "A considered edit",
                "variant", "centered"));

        sections.add(section("products-minimal", "ProductCollection",
                "eyebrow", "The collection",
                "title", "Made for everyday use",
                "description", "A concise selection with nothing unnecessary.",
                "source", "All",
                "limit", 6,
                "columns", 3,
                "showFilters", true,
                "showQuickAdd", false,
                "cardStyle", "minimal"));

        sections.add(section("story-minimal", "BrandStory",
                "eyebrow", "Our standard",
                "title", "Useful first. Beautiful because it is resolved.",
                "description", "We look for products that solve a real need, feel natural to use and remain visually relevant over time.",
                "statOneValue", "01",
                "statOneLabel", "Purpose before decoration",
                "statTwoValue", "02",
                "statTwoLabel", "Quality before quantity",
                "imageUrl", "https://images.unsplash.com/photo-1497366754035-f200968a6e72?auto=format&fit=crop&w=1400&q=84",
                "imageAlt", "Minimal creative workspace"));

        sections.add(benefitsSection(
                "benefits-minimal",
                "Simple from start to finish",
                "Secure checkout",
                "Tracked delivery",
                "Direct support",
                "Clear returns"));

        sections.add(newsletterSection());
        return page(sections);
    }

    private Map<String, Object> testimonialsSection(
            String id,
            String eyebrow,
            String title,
            String quoteOne,
            String authorOne,
            String quoteTwo,
            String authorTwo,
            String quoteThree,
            String authorThree
    ) {
        return section(id, "Testimonials",
                "eyebrow", eyebrow,
                "title", title,
                "quoteOne", quoteOne,
                "authorOne", authorOne,
                "quoteTwo", quoteTwo,
                "authorTwo", authorTwo,
                "quoteThree", quoteThree,
                "authorThree", authorThree);
    }

    private Map<String, Object> benefitsSection(
            String id,
            String title,
            String secureCheckoutText,
            String deliveryText,
            String supportText,
            String returnsText
    ) {
        return section(id, "StoreBenefits",
                "title", title,
                "secureCheckoutText", secureCheckoutText,
                "deliveryText", deliveryText,
                "supportText", supportText,
                "returnsText", returnsText);
    }

    private Map<String, Object> newsletterSection() {
        return section("newsletter-main", "Newsletter",
                "eyebrow", "Private access",
                "title", "New arrivals, thoughtful stories and occasional offers.",
                "description", "Join the list and be the first to discover what is next.",
                "buttonText", "Join the list",
                "placeholder", "Email address");
    }

    private Map<String, Object> page(List<Map<String, Object>> sections) {
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("schemaVersion", 1);
        page.put("title", "Home");
        page.put("sections", sections);
        return page;
    }

    private Map<String, Object> section(String id, String type, Object... settingEntries) {
        if (settingEntries.length % 2 != 0) {
            throw new IllegalArgumentException("Section settings must be key-value pairs");
        }

        Map<String, Object> settings = new LinkedHashMap<>();
        for (int index = 0; index < settingEntries.length; index += 2) {
            settings.put((String) settingEntries[index], settingEntries[index + 1]);
        }

        Map<String, Object> section = new LinkedHashMap<>();
        section.put("id", id);
        section.put("type", type);
        section.put("enabled", true);
        section.put("settings", settings);
        return section;
    }
}
