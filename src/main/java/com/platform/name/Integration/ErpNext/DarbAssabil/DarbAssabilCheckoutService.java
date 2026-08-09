package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionStatus;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilApiResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilCheckoutOptionsResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilCheckoutOptionsResponse.AreaOption;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilCheckoutOptionsResponse.CityOption;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilReferenceDataResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilReferenceDataResponse.BranchOption;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilShippingQuoteRequest;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilShippingQuoteResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicCreateOrderRequest;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Domain.Store.StorefrontStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilSettingsEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilSettingsRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantEntity;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DarbAssabilCheckoutService {
    private static final Logger log =
            LoggerFactory.getLogger(DarbAssabilCheckoutService.class);
    private static final String PROVIDER = "DARB_ASSABIL";
    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");
    private static final int MAX_QUOTE_ITEMS = 100;

    private final MerchantRepository merchantRepository;
    private final StorefrontRepository storefrontRepository;
    private final ProductRepository productRepository;
    private final DarbAssabilConnectionStore connectionStore;
    private final DarbAssabilSettingsRepository settingsRepository;
    private final DarbAssabilCatalogService catalogService;
    private final DarbAssabilClient client;

    public DarbAssabilCheckoutService(
            MerchantRepository merchantRepository,
            StorefrontRepository storefrontRepository,
            ProductRepository productRepository,
            DarbAssabilConnectionStore connectionStore,
            DarbAssabilSettingsRepository settingsRepository,
            DarbAssabilCatalogService catalogService,
            DarbAssabilClient client
    ) {
        this.merchantRepository = merchantRepository;
        this.storefrontRepository = storefrontRepository;
        this.productRepository = productRepository;
        this.connectionStore = connectionStore;
        this.settingsRepository = settingsRepository;
        this.catalogService = catalogService;
        this.client = client;
    }

    public DarbAssabilCheckoutOptionsResponse getOptions(String merchantSlug) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        Optional<ActiveConfiguration> configuration = activeConfiguration(merchant.getId());

        if (configuration.isEmpty()) {
            return DarbAssabilCheckoutOptionsResponse.disabled();
        }

        List<BranchOption> branches = catalogService.checkoutBranches(merchant.getId());
        List<CityOption> cities = toCities(branches);

        if (cities.isEmpty()) {
            throw new DarbAssabilIntegrationException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "DARB_ASSABIL_DESTINATIONS_UNAVAILABLE",
                    "Delivery locations are temporarily unavailable"
            );
        }

        return new DarbAssabilCheckoutOptionsResponse(
                true,
                configuration.get().settings().getOriginCountryCode(),
                cities
        );
    }

    public DarbAssabilShippingQuoteResponse quote(
            String merchantSlug,
            DarbAssabilShippingQuoteRequest request
    ) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        ActiveConfiguration configuration = requireActiveConfiguration(merchant.getId());
        Map<Long, Integer> requestedQuantities = validateAndCombineQuoteItems(request == null ? null : request.items());

        List<ProductEntity> products = productRepository.findAllByMerchantIdAndIdIn(
                merchant.getId(),
                requestedQuantities.keySet()
        );
        validateQuoteProducts(requestedQuantities, products);

        Map<Long, ProductEntity> productsById = products.stream()
                .collect(Collectors.toMap(ProductEntity::getId, Function.identity()));
        Map<Long, Integer> physicalQuantities = requestedQuantities.entrySet().stream()
                .filter(entry -> productsById.get(entry.getKey()).getProductType() != ProductType.Digital)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
        List<ProductEntity> physicalProducts = products.stream()
                .filter(product -> product.getProductType() != ProductType.Digital)
                .toList();

        if (physicalQuantities.isEmpty()) {
            return new DarbAssabilShippingQuoteResponse(
                    null,
                    ZERO_MONEY,
                    ZERO_MONEY,
                    merchantCurrency(merchant),
                    "Receiver",
                    Instant.now()
            );
        }

        QuoteDestination destination = validateQuoteDestination(
                merchant.getId(),
                configuration,
                request
        );
        return calculateQuote(
                merchant,
                configuration,
                destination,
                physicalQuantities,
                physicalProducts
        );
    }

    public DarbAssabilShippingQuoteResponse quoteForOrder(
            MerchantEntity merchant,
            ValidatedDestination destination,
            Map<Long, Integer> requestedQuantities,
            List<ProductEntity> products
    ) {
        if (merchant == null || merchant.getId() == null) {
            throw new DarbAssabilIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_MERCHANT",
                    "Merchant information is required"
            );
        }

        if (destination == null) {
            if (activeConfiguration(merchant.getId()).isPresent()) {
                throw badRequest("Delivery destination is required");
            }

            return new DarbAssabilShippingQuoteResponse(
                    null,
                    ZERO_MONEY,
                    ZERO_MONEY,
                    merchantCurrency(merchant),
                    "Receiver",
                    Instant.now()
            );
        }

        ActiveConfiguration configuration = requireActiveConfiguration(merchant.getId());
        QuoteDestination quoteDestination = new QuoteDestination(
                destination.branchId(),
                destination.countryCode(),
                destination.city(),
                destination.area(),
                destination.address(),
                destination.latitude(),
                destination.longitude()
        );

        validateQuoteProducts(requestedQuantities, products);

        return calculateQuote(
                merchant,
                configuration,
                quoteDestination,
                requestedQuantities,
                products
        );
    }

    public ValidatedDestination validateDestination(
            Long merchantId,
            PublicCreateOrderRequest request
    ) {
        Optional<ActiveConfiguration> configuration = activeConfiguration(merchantId);

        if (configuration.isEmpty()) {
            return null;
        }

        String phone = normalizeInternationalPhone(
                request.customerPhone()
        );
        String branchId = required(request.destinationBranchId(), 255, "Delivery area is required");
        String requestedCity = required(request.destinationCity(), 100, "Delivery city is required");
        String requestedArea = required(request.destinationArea(), 100, "Delivery area is required");
        String address = optional(request.destinationAddress(), 500, "Delivery address");
        GoogleMapsLocationParser.Location mapsLocation = GoogleMapsLocationParser.parse(
                request.destinationGoogleMapsUrl()
        );

        BranchMatch match = findDestination(
                catalogService.checkoutBranches(merchantId),
                branchId,
                requestedCity,
                requestedArea
        );

        if (match == null) {
            throw badRequest("Select a valid Darb Assabil delivery city and area");
        }

        String countryCode = resolveIso3CountryCode(
                match.branch().countryCode(),
                configuration.get().settings().getOriginCountryCode(),
                "Delivery country"
        );

        return new ValidatedDestination(
                PROVIDER,
                match.branch().id(),
                countryCode,
                match.branch().city(),
                match.area().area(),
                address,
                mapsLocation.latitude() == null ? match.area().latitude() : mapsLocation.latitude(),
                mapsLocation.longitude() == null ? match.area().longitude() : mapsLocation.longitude(),
                mapsLocation.url(),
                phone
        );
    }

    private DarbAssabilShippingQuoteResponse calculateQuote(
            MerchantEntity merchant,
            ActiveConfiguration configuration,
            QuoteDestination destination,
            Map<Long, Integer> requestedQuantities,
            List<ProductEntity> products
    ) {
        DarbAssabilSettingsEntity settings = configuration.settings();
        String serviceId = requiredConfiguration(
                settings.getDefaultServiceId(),
                "A default Darb Assabil delivery service must be selected before delivery prices can be calculated"
        );
        // Delivery is always collected from the receiver. Product collection is
        // controlled separately on the final shipment payload.
        String paymentBy = "Receiver";
        String currency = merchantCurrency(merchant);

        Map<Long, ProductEntity> productsById = products.stream()
                .collect(Collectors.toMap(ProductEntity::getId, Function.identity()));

        List<Map<String, Object>> providerProducts = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : requestedQuantities.entrySet()) {
            ProductEntity product = productsById.get(entry.getKey());
            providerProducts.add(providerProduct(
                    product,
                    entry.getValue(),
                    currency
            ));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", addressPayload(
                requireIso3CountryCode(
                        settings.getOriginCountryCode(),
                        "Pickup country"
                ),
                settings.getOriginCity(),
                settings.getOriginArea(),
                settings.getOriginAddress(),
                settings.getOriginLatitude(),
                settings.getOriginLongitude()
        ));
        payload.put("service", serviceId);
        payload.put("products", providerProducts);
        payload.put("paymentBy", paymentBy.toLowerCase(Locale.ROOT));
        payload.put("to", addressPayload(
                destination.countryCode(),
                destination.city(),
                destination.area(),
                destination.address(),
                destination.latitude(),
                destination.longitude()
        ));
        payload.put("isPickup", false);

        log.info(
                "Calculating Darb Assabil quote for merchant {} with pickupCountry={} and deliveryCountry={}",
                merchant.getId(),
                ((Map<?, ?>) payload.get("from")).get("countryCode"),
                ((Map<?, ?>) payload.get("to")).get("countryCode")
        );

        DarbAssabilApiResponse response;
        try {
            response = client.calculateShipping(
                    connectionStore.credentials(configuration.connection()),
                    payload
            );
        } catch (DarbAssabilIntegrationException exception) {
            log.warn(
                    "Darb Assabil quote failed for merchant {} using service {}: code={}",
                    merchant.getId(),
                    serviceId,
                    exception.getErrorCode()
            );

            /*
             * Preserve the provider error code and safe message. The previous
             * implementation converted every failure into the same 503, which
             * made configuration errors indistinguishable from outages.
             */
            throw exception;
        }

        return parseQuote(response.data(), serviceId, currency, paymentBy);
    }

    private DarbAssabilShippingQuoteResponse parseQuote(
            JsonNode data,
            String serviceId,
            String fallbackCurrency,
            String paymentBy
    ) {
        if (data == null || data.isNull() || data.isMissingNode()) {
            throw invalidQuoteResponse();
        }

        BigDecimal shippingAmount = ZERO_MONEY;
        String currency = firstNonBlank(fallbackCurrency, "LYD");
        boolean shippingItemFound = false;

        JsonNode invoices = data.path("invoices");
        if (invoices.isArray()) {
            for (JsonNode invoice : invoices) {
                String invoiceCurrency = text(invoice, "currency");
                if (invoiceCurrency != null) {
                    currency = invoiceCurrency.toUpperCase(Locale.ROOT);
                }

                JsonNode items = invoice.path("items");
                if (!items.isArray()) {
                    continue;
                }

                for (JsonNode item : items) {
                    String type = text(item, "type");
                    if (!shippingChargeType(type)) {
                        continue;
                    }

                    BigDecimal amount = decimal(item, "amount");
                    if (amount == null || amount.signum() < 0) {
                        continue;
                    }

                    String itemCurrency = text(item, "currency");
                    if (itemCurrency != null) {
                        currency = itemCurrency.toUpperCase(Locale.ROOT);
                    }

                    shippingAmount = shippingAmount.add(amount);
                    shippingItemFound = true;
                }
            }
        }

        if (!shippingItemFound) {
            throw invalidQuoteResponse();
        }

        shippingAmount = shippingAmount.setScale(2, RoundingMode.HALF_UP);
        BigDecimal customerShippingAmount = shippingAmount;

        return new DarbAssabilShippingQuoteResponse(
                serviceId,
                shippingAmount,
                customerShippingAmount,
                currency,
                paymentBy,
                Instant.now()
        );
    }

    private QuoteDestination validateQuoteDestination(
            Long merchantId,
            ActiveConfiguration configuration,
            DarbAssabilShippingQuoteRequest request
    ) {
        if (request == null) {
            throw badRequest("Delivery destination is required");
        }

        String branchId = required(request.destinationBranchId(), 255, "Delivery area is required");
        String requestedCity = required(request.destinationCity(), 100, "Delivery city is required");
        String requestedArea = required(request.destinationArea(), 100, "Delivery area is required");
        String address = optional(request.destinationAddress(), 500, "Delivery address");

        BranchMatch match = findDestination(
                catalogService.checkoutBranches(merchantId),
                branchId,
                requestedCity,
                requestedArea
        );

        if (match == null) {
            throw badRequest("Select a valid Darb Assabil delivery city and area");
        }

        String countryCode = resolveIso3CountryCode(
                match.branch().countryCode(),
                configuration.settings().getOriginCountryCode(),
                "Delivery country"
        );

        return new QuoteDestination(
                match.branch().id(),
                countryCode,
                match.branch().city(),
                match.area().area(),
                address,
                match.area().latitude(),
                match.area().longitude()
        );
    }

    private Map<Long, Integer> validateAndCombineQuoteItems(
            List<DarbAssabilShippingQuoteRequest.Item> items
    ) {
        if (items == null || items.isEmpty() || items.size() > MAX_QUOTE_ITEMS) {
            throw badRequest("The cart must contain between 1 and 100 items");
        }

        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (DarbAssabilShippingQuoteRequest.Item item : items) {
            if (item == null || item.productId() == null || item.productId() <= 0) {
                throw badRequest("A valid product is required");
            }
            if (item.quantity() == null || item.quantity() < 1 || item.quantity() > 10_000) {
                throw badRequest("Product quantity is invalid");
            }
            try {
                quantities.merge(
                        item.productId(),
                        item.quantity(),
                        Math::addExact
                );
            } catch (ArithmeticException exception) {
                throw badRequest("Product quantity is invalid");
            }
        }

        return quantities;
    }

    private void validateQuoteProducts(
            Map<Long, Integer> requestedQuantities,
            List<ProductEntity> products
    ) {
        Set<Long> requestedIds = new LinkedHashSet<>(requestedQuantities.keySet());
        Set<Long> foundIds = products == null
                ? Set.of()
                : products.stream().map(ProductEntity::getId).collect(Collectors.toSet());

        if (!foundIds.containsAll(requestedIds)) {
            throw badRequest("One or more products are unavailable");
        }

        Map<Long, ProductEntity> productsById = products.stream()
                .collect(Collectors.toMap(ProductEntity::getId, Function.identity()));

        for (Map.Entry<Long, Integer> entry : requestedQuantities.entrySet()) {
            ProductEntity product = productsById.get(entry.getKey());
            if (product.getProductStatus() != ProductStatus.Active
                    || product.getPrice() == null
                    || product.getPrice().signum() < 0
                    || product.getStockQuantity() == null
                    || product.getStockQuantity() < entry.getValue()) {
                throw badRequest("One or more products are unavailable");
            }
        }
    }

    private Map<String, Object> providerProduct(
            ProductEntity product,
            Integer quantity,
            String currency
    ) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("title", providerTitle(product));
        value.put("quantity", quantity);

        value.put("widthCM", requireShippingDimension(product.getWidthCM(), "width"));
        value.put("heightCM", requireShippingDimension(product.getHeightCM(), "height"));
        value.put("lengthCM", requireShippingDimension(product.getLengthCM(), "length"));

        value.put("amount", product.getPrice().setScale(2, RoundingMode.HALF_UP));
        value.put(
                "currency",
                toDarbCurrencyCode(currency)
        );
        value.put("isChargeable", false);
        value.put("allowInspection", product.isAllowInspection());
        value.put("allowTesting", product.isAllowTesting());
        value.put("isFragile", product.isFragile());
        return value;
    }

    private BigDecimal requireShippingDimension(BigDecimal value, String label) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest("Product shipping " + label + " must be greater than zero");
        }

        return value.stripTrailingZeros();
    }

    private String providerTitle(ProductEntity product) {
        String name = product.getName() == null ? "" : product.getName().trim();
        if (name.length() >= 3) {
            return name.substring(0, Math.min(name.length(), 100));
        }
        return "Item " + product.getId();
    }

    private Map<String, Object> addressPayload(
            String countryCode,
            String city,
            String area,
            String address,
            BigDecimal latitude,
            BigDecimal longitude
    ) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put(
                "countryCode",
                toDarbCountryCode(
                        countryCode,
                        "Shipping country"
                )
        );
        value.put("city", requiredConfiguration(city, "Shipping city is not configured"));
        value.put("area", requiredConfiguration(area, "Shipping area is not configured"));

        String normalizedAddress = truncate(optional(address, 500, "Delivery address"), 100);
        if (normalizedAddress != null) {
            value.put("address", normalizedAddress);
        }

        if (latitude != null && longitude != null) {
            Map<String, Object> location = new LinkedHashMap<>();
            location.put("lat", latitude);
            location.put("long", longitude);
            value.put("location", location);
        }

        return value;
    }

    /**
     * Darb Assabil validates an ISO-3166 alpha-3 code, but its API expects
     * that code in lowercase (for example, LBY becomes lby).
     *
     * The platform keeps canonical ISO-3 values in uppercase internally and
     * applies this provider-specific casing only while serializing the Darb
     * request.
     */
    private String toDarbCountryCode(
            String value,
            String label
    ) {
        return requireIso3CountryCode(value, label)
                .toLowerCase(Locale.ROOT);
    }

    private String resolveIso3CountryCode(
            String preferredValue,
            String fallbackValue,
            String label
    ) {
        String preferred =
                normalizeIso3CountryCode(preferredValue);

        if (preferred != null) {
            return preferred;
        }

        String fallback =
                normalizeIso3CountryCode(fallbackValue);

        if (fallback != null) {
            return fallback;
        }

        throw invalidCountryCode(label);
    }

    private String requireIso3CountryCode(
            String value,
            String label
    ) {
        String normalized =
                normalizeIso3CountryCode(value);

        if (normalized == null) {
            throw invalidCountryCode(label);
        }

        return normalized;
    }

    private String normalizeIso3CountryCode(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String candidate = value.trim();
        String uppercase =
                candidate.toUpperCase(Locale.ROOT);

        for (String iso2 : Locale.getISOCountries()) {
            Locale countryLocale = Locale.of("", iso2);
            String iso3;

            try {
                iso3 = countryLocale.getISO3Country();
            } catch (MissingResourceException ignored) {
                continue;
            }

            if (
                    iso2.equalsIgnoreCase(uppercase)
                            || iso3.equalsIgnoreCase(uppercase)
                            || countryLocale
                            .getDisplayCountry(Locale.ENGLISH)
                            .equalsIgnoreCase(candidate)
                            || countryLocale
                            .getDisplayCountry(Locale.forLanguageTag("ar"))
                            .equalsIgnoreCase(candidate)
            ) {
                return iso3.toUpperCase(Locale.ROOT);
            }
        }

        return null;
    }

    private DarbAssabilIntegrationException invalidCountryCode(
            String label
    ) {
        return new DarbAssabilIntegrationException(
                HttpStatus.BAD_REQUEST,
                "INVALID_DARB_ASSABIL_COUNTRY_CODE",
                label
                        + " must be a valid ISO-3166 alpha-2, alpha-3, English country name, or Arabic country name"
        );
    }

    private Optional<ActiveConfiguration> activeConfiguration(Long merchantId) {
        Optional<DarbAssabilConnectionEntity> connection = connectionStore.find(merchantId)
                .filter(candidate -> candidate.getStatus() == DarbAssabilConnectionStatus.Connected);

        if (connection.isEmpty()) {
            return Optional.empty();
        }

        Optional<DarbAssabilSettingsEntity> settings = settingsRepository.findByMerchantId(merchantId)
                .filter(this::checkoutConfigured);

        return settings.map(value -> new ActiveConfiguration(connection.get(), value));
    }

    private ActiveConfiguration requireActiveConfiguration(Long merchantId) {
        return activeConfiguration(merchantId).orElseThrow(() ->
                new DarbAssabilIntegrationException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "DARB_ASSABIL_CHECKOUT_UNAVAILABLE",
                        "Delivery is temporarily unavailable"
                )
        );
    }

    private boolean checkoutConfigured(DarbAssabilSettingsEntity settings) {
        return notBlank(settings.getOriginCountryCode())
                && notBlank(settings.getOriginCity())
                && notBlank(settings.getOriginArea())
                && notBlank(settings.getDefaultServiceId());
    }

    private List<CityOption> toCities(List<BranchOption> branches) {
        Map<String, CityAccumulator> cities = new LinkedHashMap<>();

        if (branches == null) {
            return List.of();
        }

        for (BranchOption branch : branches) {
            if (branch == null || !notBlank(branch.id()) || !notBlank(branch.city())) {
                continue;
            }

            String cityKey = textKey(branch.city());
            CityAccumulator city = cities.computeIfAbsent(
                    cityKey,
                    ignored -> new CityAccumulator(branch.city().trim())
            );

            if (branch.areas() == null) {
                continue;
            }

            for (DarbAssabilReferenceDataResponse.AreaOption area : branch.areas()) {
                if (area == null || !notBlank(area.area())) {
                    continue;
                }

                String areaKey = textKey(area.area());
                city.areas.putIfAbsent(
                        areaKey,
                        new AreaOption(
                                branch.id().trim(),
                                area.area().trim(),
                                area.latitude(),
                                area.longitude()
                        )
                );
            }
        }

        List<CityOption> result = new ArrayList<>();
        for (CityAccumulator city : cities.values()) {
            List<AreaOption> areas = city.areas.values().stream()
                    .sorted(Comparator.comparing(AreaOption::area, String.CASE_INSENSITIVE_ORDER))
                    .toList();

            if (!areas.isEmpty()) {
                result.add(new CityOption(city.name, areas));
            }
        }

        result.sort(Comparator.comparing(CityOption::city, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(result);
    }

    private BranchMatch findDestination(
            List<BranchOption> branches,
            String branchId,
            String city,
            String area
    ) {
        if (branches == null) {
            return null;
        }

        for (BranchOption branch : branches) {
            if (branch == null || !same(branch.id(), branchId) || !same(branch.city(), city)) {
                continue;
            }

            if (branch.areas() == null) {
                continue;
            }

            for (DarbAssabilReferenceDataResponse.AreaOption option : branch.areas()) {
                if (option != null && same(option.area(), area)) {
                    return new BranchMatch(branch, option);
                }
            }
        }

        return null;
    }

    private MerchantEntity resolvePublishedMerchant(String merchantSlug) {
        if (merchantSlug == null) {
            throw storeUnavailable();
        }

        String normalizedSlug = merchantSlug.trim().toLowerCase(Locale.ROOT);
        if (normalizedSlug.isEmpty()
                || normalizedSlug.length() > 180
                || !normalizedSlug.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) {
            throw storeUnavailable();
        }

        MerchantEntity merchant = merchantRepository.findBySlugIgnoreCase(normalizedSlug)
                .orElseThrow(this::storeUnavailable);

        boolean published = storefrontRepository.findByMerchantId(merchant.getId())
                .filter(storefront -> storefront.getStatus() == StorefrontStatus.Published)
                .isPresent();

        if (!published) {
            throw storeUnavailable();
        }

        return merchant;
    }

    private String required(String value, int maximumLength, String message) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty() || normalized.length() > maximumLength) {
            throw badRequest(message);
        }
        return normalized;
    }

    private String optional(String value, int maximumLength, String fieldName) {
        if (value == null) {
            return null;
        }

        String normalized = value.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.length() > maximumLength) {
            throw badRequest(fieldName + " cannot exceed " + maximumLength + " characters");
        }
        return normalized;
    }

    private String requiredConfiguration(String value, String message) {
        if (!notBlank(value)) {
            throw new DarbAssabilIntegrationException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "DARB_ASSABIL_SHIPPING_NOT_CONFIGURED",
                    message
            );
        }
        return value.trim();
    }

    private String normalizeInternationalPhone(
            String value
    ) {
        String normalized = required(
                value,
                40,
                "Phone number is required for delivery"
        ).replaceAll("[\\s().-]", "");

        if (!normalized.matches("^\\+[1-9]\\d{7,14}$")) {
            throw badRequest(
                    "Use international phone format, for example +218912345678"
            );
        }

        return normalized;
    }

    /**
     * Darb's shipment and quote product payloads expect lowercase ISO
     * currency codes such as "lyd".
     */
    private String toDarbCurrencyCode(
            String value
    ) {
        String normalized =
                requiredConfiguration(
                        value,
                        "Store currency is not configured"
                )
                        .toUpperCase(Locale.ROOT);

        if (!normalized.matches("[A-Z]{3}")) {
            throw new DarbAssabilIntegrationException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "DARB_ASSABIL_INVALID_CURRENCY",
                    "Store currency must be a three-letter ISO code"
            );
        }

        return normalized.toLowerCase(Locale.ROOT);
    }

    private String normalizePaymentBy(String value) {
        if (value == null) {
            return "Receiver";
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "sender" -> "Sender";
            case "sales" -> "Sales";
            default -> "Receiver";
        };
    }

    private String merchantCurrency(MerchantEntity merchant) {
        return firstNonBlank(merchant == null ? null : merchant.getCurrencyCode(), "LYD");
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (notBlank(value)) {
                return value.trim().toUpperCase(Locale.ROOT);
            }
        }
        return null;
    }

    private boolean same(String left, String right) {
        return notBlank(left) && notBlank(right) && textKey(left).equals(textKey(right));
    }

    private String textKey(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private boolean shippingChargeType(String type) {
        if (type == null) {
            return false;
        }
        return switch (type.trim().toLowerCase(Locale.ROOT)) {
            case "shipping", "package-charge" -> true;
            default -> false;
        };
    }

    private String text(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual()) {
            return null;
        }
        String normalized = value.asText().trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private BigDecimal decimal(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        return value != null && value.isNumber() ? value.decimalValue() : null;
    }

    private String truncate(String value, int maximumLength) {
        if (value == null) {
            return null;
        }
        return value.substring(0, Math.min(value.length(), maximumLength));
    }

    private DarbAssabilIntegrationException invalidQuoteResponse() {
        return new DarbAssabilIntegrationException(
                HttpStatus.BAD_GATEWAY,
                "DARB_ASSABIL_INVALID_QUOTE_RESPONSE",
                "Delivery price could not be read from Darb Assabil"
        );
    }

    private DarbAssabilIntegrationException badRequest(String message) {
        return new DarbAssabilIntegrationException(
                HttpStatus.BAD_REQUEST,
                "INVALID_DARB_ASSABIL_DESTINATION",
                message
        );
    }

    private DarbAssabilIntegrationException storeUnavailable() {
        return new DarbAssabilIntegrationException(
                HttpStatus.NOT_FOUND,
                "STOREFRONT_NOT_FOUND",
                "This store does not exist or is not published"
        );
    }

    public record ValidatedDestination(
            String provider,
            String branchId,
            String countryCode,
            String city,
            String area,
            String address,
            BigDecimal latitude,
            BigDecimal longitude,
            String googleMapsUrl,
            String receiverPhone
    ) {
    }

    private record QuoteDestination(
            String branchId,
            String countryCode,
            String city,
            String area,
            String address,
            BigDecimal latitude,
            BigDecimal longitude
    ) {
    }

    private record ActiveConfiguration(
            DarbAssabilConnectionEntity connection,
            DarbAssabilSettingsEntity settings
    ) {
    }

    private record BranchMatch(
            BranchOption branch,
            DarbAssabilReferenceDataResponse.AreaOption area
    ) {
    }

    private static final class CityAccumulator {
        private final String name;
        private final Map<String, AreaOption> areas = new LinkedHashMap<>();

        private CityAccumulator(String name) {
            this.name = name;
        }
    }
}
