package com.platform.name.Buisness.Store.Public;

import com.platform.name.Buisness.Subscription.MerchantSubscriptionService;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Domain.Product.ProductColor;
import com.platform.name.Domain.Store.Public.PublicStorefrontResponse;
import com.platform.name.Domain.Store.StorefrontCustomDomainStatus;
import com.platform.name.Domain.Store.StorefrontPageType;
import com.platform.name.Domain.Store.StorefrontStatus;

import com.platform.name.Persistence.Entity.Merchant.MerchantEntity;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontEntity;
import com.platform.name.Persistence.Entity.Store.StorefrontCustomDomainEntity;
import com.platform.name.Persistence.Entity.Store.StorefrontCustomDomainRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;

import com.platform.name.Persistence.Entity.Store.page.StorefrontPageEntity;
import com.platform.name.Persistence.Entity.Store.page.StorefrontPageRepository;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.BeanWrapper;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.net.IDN;

@Service("publicStorefrontService")
@RequiredArgsConstructor
public class PublicStorefrontService {

    private static final int MAX_PRODUCT_IMAGES = 10;

    private final MerchantRepository merchantRepository;
    private final StorefrontRepository storefrontRepository;
    private final StorefrontCustomDomainRepository customDomainRepository;
    private final StorefrontPageRepository storefrontPageRepository;
    private final ProductRepository productRepository;
    private final MerchantSubscriptionService merchantSubscriptionService;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public PublicStorefrontResponse getPublishedStorefront(String merchantSlug) {
        String normalizedSlug = normalizeSlug(merchantSlug);

        MerchantEntity merchant = merchantRepository.findBySlugIgnoreCase(normalizedSlug).orElseThrow(this::storeUnavailable);
        return getPublishedStorefront(merchant, normalizedSlug);
    }

    /**
     * Resolves only domains that Cloudflare has verified and activated. The
     * hostname is never used to choose a storefront until that provider state
     * is persisted, which prevents an unverified domain claim from exposing a
     * merchant's store.
     */
    @Transactional(readOnly = true)
    public PublicStorefrontResponse getPublishedStorefrontByCustomDomain(String hostname) {
        StorefrontCustomDomainEntity domain = customDomainRepository
                .findByHostnameAndStatus(
                        normalizeHostname(hostname),
                        StorefrontCustomDomainStatus.Active
                )
                .orElseThrow(this::storeUnavailable);

        MerchantEntity merchant = merchantRepository
                .findById(domain.getMerchantId())
                .orElseThrow(this::storeUnavailable);

        return getPublishedStorefront(merchant, stringProperty(merchant, "slug", ""));
    }

    private PublicStorefrontResponse getPublishedStorefront(
            MerchantEntity merchant,
            String fallbackSlug
    ) {
        if (!merchantSubscriptionService.isStorefrontAccessAllowed(merchant.getId())) {
            throw storeUnavailable();
        }

        StorefrontEntity storefront = storefrontRepository.findByMerchantId(merchant.getId())
                        .filter(candidate -> candidate.getStatus() == StorefrontStatus.Published)
                        .orElseThrow(this::storeUnavailable);

        if (storefront.getPublishedThemeSettings() == null) {
            throw storeUnavailable();
        }

        List<StorefrontPageEntity> publishedPageEntities = storefrontPageRepository.findAllByStorefrontIdOrderByIdAsc(storefront.getId())
                        .stream()
                        .filter(page -> page.getPublishedContent() != null)
                        .toList();

        boolean hasPublishedHome = publishedPageEntities.stream().anyMatch(page -> page.getPageType() == StorefrontPageType.Home && !page.getPublishedContent().isEmpty());

        if (!hasPublishedHome) {
            throw storeUnavailable();
        }

        String currencyCode = stringProperty(merchant, "currencyCode", "EUR")
                        .trim()
                        .toUpperCase(Locale.ROOT);

        List<PublicStorefrontResponse.Page> pages = publishedPageEntities.stream()
                        .map(this::toPublicPage)
                        .toList();

        List<PublicStorefrontResponse.Product> products = productRepository.findAllByMerchantIdAndProductStatusOrderByCreatedAtDesc(merchant.getId(), ProductStatus.Active)
                        .stream()
                        .map(product -> toPublicProduct(product, currencyCode)
                        )
                        .toList();

        return new PublicStorefrontResponse(new PublicStorefrontResponse.Merchant(
                        merchant.getId(),
                        stringProperty(merchant, "name", "Store"),
                        stringProperty(merchant, "slug", fallbackSlug)),
                toPublicStorefront(storefront),
                pages,
                products
        );
    }

    private PublicStorefrontResponse.StorefrontData toPublicStorefront(StorefrontEntity storefront) {
        return new PublicStorefrontResponse.StorefrontData(
                storefront.getId(),
                storefront.getMerchantId(),
                storefront.getStatus(),
                storefront.getSetupStatus(),
                storefront.getLayoutPreset(),
                storefront.getThemePreset(),
                Map.of(),
                deepCopyOrEmpty(storefront.getPublishedThemeSettings()),
                storefront.getSchemaVersion(),
                storefront.getSetupCompletedAt(),
                storefront.getPublishedAt(),
                storefront.getCreatedAt(),
                storefront.getUpdatedAt()
        );
    }

    private PublicStorefrontResponse.Page toPublicPage(StorefrontPageEntity page) {
        return new PublicStorefrontResponse.Page(
                page.getId(),
                page.getStorefrontId(),
                page.getPageType(),
                page.getSlug(),
                page.getTitle(),
                Map.of(),
                deepCopyOrEmpty(page.getPublishedContent()),
                page.getSchemaVersion(),
                page.getPublishedAt(),
                page.getCreatedAt(),
                page.getUpdatedAt()
        );
    }

    private PublicStorefrontResponse.Product toPublicProduct(ProductEntity product, String currencyCode) {
        int stockQuantity = product.getStockQuantity() == null ? 0 : Math.max(0, product.getStockQuantity());

        return new PublicStorefrontResponse.Product(
                product.getId(),
                stringProperty(product, "slug", "product-" + product.getId()),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                isCurrencyCode(currencyCode) ? currencyCode : "EUR",
                stringListProperty(product, "images", MAX_PRODUCT_IMAGES),
                ProductStatus.Active.name(),
                stockQuantity,
                stockQuantity > 0,
                booleanProperty(product, "featured", false),
                product.getProductType(),
                product.getCategory() == null ? null : product.getCategory().getName(),
                product.getColors() == null ? List.of() : product.getColors().stream()
                        .map(color -> new ProductColor(
                                color.getName(),
                                color.getHex(),
                                color.getSku(),
                                color.getImageUrls() == null ? List.of() : List.copyOf(color.getImageUrls()),
                                color.getPrice(),
                                color.getUnitCost(),
                                color.getStockQuantity()
                        )).toList()
        );
    }

    private String normalizeSlug(String merchantSlug) {
        if (merchantSlug == null) {
            throw storeUnavailable();
        }

        String normalized = merchantSlug.trim().toLowerCase(Locale.ROOT);

        if (normalized.isEmpty() || normalized.length() > 180 || !normalized.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) {
            throw storeUnavailable();
        }

        return normalized;
    }

    private String normalizeHostname(String hostname) {
        if (hostname == null) {
            throw storeUnavailable();
        }

        String raw = hostname.trim().toLowerCase(Locale.ROOT);
        if (raw.isEmpty() || raw.length() > 253 || raw.contains("://") || raw.contains("/") || raw.contains("@")) {
            throw storeUnavailable();
        }

        try {
            String ascii = IDN.toASCII(raw, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            if (!ascii.matches("(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}")) {
                throw storeUnavailable();
            }
            return ascii;
        } catch (IllegalArgumentException exception) {
            throw storeUnavailable();
        }
    }

    private boolean isCurrencyCode(String value) {
        return value != null && value.matches("[A-Z]{3}");
    }

    private String stringProperty(Object bean, String propertyName, String fallback) {
        BeanWrapper values = PropertyAccessorFactory.forBeanPropertyAccess(bean);

        if (!values.isReadableProperty(propertyName)) {
            return fallback;
        }

        Object value = values.getPropertyValue(propertyName);

        if (value == null) {
            return fallback;
        }

        String normalized = value.toString().trim();

        return normalized.isEmpty()
                ? fallback
                : normalized;
    }

    private boolean booleanProperty(Object bean, String propertyName, boolean fallback) {
        BeanWrapper values = PropertyAccessorFactory.forBeanPropertyAccess(bean);

        if (!values.isReadableProperty(propertyName)) {
            return fallback;
        }

        Object value = values.getPropertyValue(propertyName);

        return value instanceof Boolean booleanValue
                ? booleanValue
                : fallback;
    }

    private List<String> stringListProperty(Object bean, String propertyName, int maximumItems) {
        BeanWrapper values = PropertyAccessorFactory.forBeanPropertyAccess(bean);

        if (!values.isReadableProperty(propertyName)) {
            return List.of();
        }

        Object rawValue = values.getPropertyValue(propertyName);

        if (!(rawValue instanceof Iterable<?> iterable)) {
            return List.of();
        }

        List<String> result = new ArrayList<>();

        for (Object item : iterable) {
            if (!(item instanceof String image)) {
                continue;
            }

            String normalized = image.trim();

            if (normalized.isEmpty() || result.contains(normalized)) {
                continue;
            }

            result.add(normalized);

            if (result.size() >= maximumItems) {
                break;
            }
        }

        return List.copyOf(result);
    }

    private Map<String, Object> deepCopyOrEmpty(
            Map<String, Object> source
    ) {
        if (source == null) {
            return Map.of();
        }

        return objectMapper.convertValue(source, new TypeReference<LinkedHashMap<String, Object>>() {}
        );
    }

    private ResponseStatusException storeUnavailable() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "This store does not exist or is not published");
    }
}
