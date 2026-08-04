package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import com.platform.name.Config.DarbAssabil.DarbAssabilIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilApiResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilReferenceDataResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilReferenceDataResponse.AreaOption;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilReferenceDataResponse.BranchOption;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilReferenceDataResponse.ServiceRateOption;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilReferenceDataResponse.ServiceRatesStatus;
import lombok.extern.slf4j.Slf4j;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionEntity;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class DarbAssabilCatalogService {
    private static final int REFERENCE_DATA_LIMIT = 200;
    private static final Duration DEFAULT_CACHE_TTL = Duration.ofMinutes(15);

    private final DarbAssabilMerchantAccessService accessService;
    private final DarbAssabilConnectionService connectionService;
    private final DarbAssabilConnectionStore connectionStore;
    private final DarbAssabilClient client;
    private final DarbAssabilIntegrationProperties properties;
    private final Map<Long, CachedReferenceData> referenceCache = new ConcurrentHashMap<>();
    private final Map<Long, CachedCheckoutBranches> checkoutBranchCache = new ConcurrentHashMap<>();

    public DarbAssabilCatalogService(
            DarbAssabilMerchantAccessService accessService,
            DarbAssabilConnectionService connectionService,
            DarbAssabilConnectionStore connectionStore,
            DarbAssabilClient client,
            DarbAssabilIntegrationProperties properties
    ) {
        this.accessService = accessService;
        this.connectionService = connectionService;
        this.connectionStore = connectionStore;
        this.client = client;
        this.properties = properties;
    }

    public DarbAssabilApiResponse walletMetadata(Long merchantId, String authProviderSubject) {
        DarbAssabilConnectionEntity connection = authorizedConnection(merchantId, authProviderSubject);
        return client.walletMetadata(connectionStore.credentials(connection));
    }

    public DarbAssabilApiResponse branches(
            Long merchantId,
            String authProviderSubject,
            String remoteId,
            String search,
            int offset,
            int limit
    ) {
        DarbAssabilConnectionEntity connection = authorizedConnection(merchantId, authProviderSubject);
        return client.publicBranches(
                connectionStore.credentials(connection),
                remoteId,
                search,
                offset,
                limit
        );
    }

    public DarbAssabilApiResponse serviceRates(
            Long merchantId,
            String authProviderSubject,
            String remoteId,
            String search,
            int offset,
            int limit
    ) {
        DarbAssabilConnectionEntity connection = authorizedConnection(merchantId, authProviderSubject);
        return client.publicServiceRates(
                connectionStore.credentials(connection),
                remoteId,
                search,
                offset,
                limit
        );
    }

    public DarbAssabilReferenceDataResponse referenceData(
            Long merchantId,
            String authProviderSubject,
            boolean refresh
    ) {
        DarbAssabilConnectionEntity connection = authorizedConnection(merchantId, authProviderSubject);
        Instant now = Instant.now();
        CachedReferenceData cached = referenceCache.get(merchantId);

        if (!refresh && cached != null && cached.matches(connection, now)) {
            return cached.response();
        }

        DarbAssabilCredentials credentials = connectionStore.credentials(connection);
        DarbAssabilApiResponse branchesResponse = client.publicBranches(
                credentials,
                null,
                "",
                0,
                REFERENCE_DATA_LIMIT
        );
        List<ServiceRateOption> serviceRates = List.of();
        ServiceRatesStatus serviceRatesStatus = ServiceRatesStatus.AVAILABLE;
        try {
            DarbAssabilApiResponse ratesResponse = client.publicServiceRates(
                    credentials,
                    null,
                    "",
                    0,
                    REFERENCE_DATA_LIMIT
            );
            serviceRates = parseServiceRates(ratesResponse.data());
        } catch (DarbAssabilIntegrationException exception) {
            serviceRatesStatus = "DARB_ASSABIL_PICKUP_DETAILS_REQUIRED".equals(exception.getErrorCode())
                    ? ServiceRatesStatus.PICKUP_DETAILS_REQUIRED
                    : ServiceRatesStatus.UNAVAILABLE;
            log.warn(
                    "Darb Assabil service rates were unavailable for merchant {}: {}",
                    merchantId,
                    exception.getErrorCode()
            );
        }

        Instant fetchedAt = Instant.now();
        Instant expiresAt = fetchedAt.plus(cacheTtl());
        DarbAssabilReferenceDataResponse response = new DarbAssabilReferenceDataResponse(
                parseBranches(branchesResponse.data()),
                serviceRates,
                serviceRatesStatus,
                fetchedAt,
                expiresAt
        );

        referenceCache.put(
                merchantId,
                new CachedReferenceData(
                        connection.getId(),
                        connection.getVersion(),
                        response
                )
        );
        return response;
    }

    public List<BranchOption> checkoutBranches(Long merchantId) {
        DarbAssabilConnectionEntity connection = connectionStore.find(merchantId)
                .filter(candidate -> candidate.getStatus() == com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionStatus.Connected)
                .orElseThrow(() -> new DarbAssabilIntegrationException(
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                        "DARB_ASSABIL_CHECKOUT_UNAVAILABLE",
                        "Delivery options are temporarily unavailable"
                ));

        Instant now = Instant.now();
        CachedCheckoutBranches cached = checkoutBranchCache.get(merchantId);
        if (cached != null && cached.matches(connection, now)) {
            return cached.branches();
        }

        DarbAssabilApiResponse branchesResponse = client.publicBranches(
                connectionStore.credentials(connection),
                null,
                "",
                0,
                REFERENCE_DATA_LIMIT
        );

        List<BranchOption> branches = parseBranches(branchesResponse.data());
        checkoutBranchCache.put(
                merchantId,
                new CachedCheckoutBranches(
                        connection.getId(),
                        connection.getVersion(),
                        branches,
                        now.plus(cacheTtl())
                )
        );
        return branches;
    }

    public void clearReferenceCache(Long merchantId) {
        if (merchantId != null) {
            referenceCache.remove(merchantId);
            checkoutBranchCache.remove(merchantId);
        }
    }

    private List<BranchOption> parseBranches(JsonNode data) {
        List<BranchOption> branches = new ArrayList<>();
        for (JsonNode branch : results(data)) {
            List<AreaOption> areas = parseAreas(branch.path("areas"));
            String topLevelArea = text(branch, "area");
            if (topLevelArea != null && areas.stream().noneMatch(area -> topLevelArea.equals(area.area()))) {
                areas.addFirst(new AreaOption(topLevelArea, null, null, null, null));
            }

            branches.add(new BranchOption(
                    firstText(branch, "_id", "id"),
                    text(branch, "branchGroup"),
                    text(branch, "branchCode"),
                    normalizeCountryCode(text(branch, "countryCode")),
                    text(branch, "city"),
                    topLevelArea,
                    text(branch, "currency"),
                    List.copyOf(areas)
            ));
        }
        return List.copyOf(branches);
    }

    private List<AreaOption> parseAreas(JsonNode areaNodes) {
        if (areaNodes == null || !areaNodes.isArray()) {
            return new ArrayList<>();
        }

        Map<String, AreaOption> uniqueAreas = new LinkedHashMap<>();
        for (JsonNode areaNode : areaNodes) {
            String areaName = text(areaNode, "area");
            if (areaName == null) {
                continue;
            }

            JsonNode coordinates = areaNode.path("geoPoint").path("coordinates");
            BigDecimal longitude = coordinate(coordinates, 0);
            BigDecimal latitude = coordinate(coordinates, 1);
            uniqueAreas.putIfAbsent(
                    areaName,
                    new AreaOption(
                            areaName,
                            decimal(areaNode, "deliveryRate"),
                            decimal(areaNode, "pickupRate"),
                            latitude,
                            longitude
                    )
            );
        }
        return new ArrayList<>(uniqueAreas.values());
    }

    private List<ServiceRateOption> parseServiceRates(JsonNode data) {
        List<ServiceRateOption> rates = new ArrayList<>();
        for (JsonNode rate : results(data)) {
            String resolvedServiceId = serviceId(rate);
            String title = text(rate, "title");

            log.debug(
                    "Resolved Darb Assabil service rate title='{}', rateId='{}', serviceId='{}'",
                    title,
                    firstText(rate, "_id", "id"),
                    resolvedServiceId
            );

            rates.add(new ServiceRateOption(
                    resolvedServiceId,
                    title,
                    integer(rate, "priority"),
                    stringList(rate.path("attributes")),
                    text(rate, "currency"),
                    decimal(rate, "amount"),
                    rate.path("isPrimary").asBoolean(false)
            ));
        }
        return List.copyOf(rates);
    }

    private List<JsonNode> results(JsonNode data) {
        if (data == null || !data.isObject()) {
            return List.of();
        }
        JsonNode results = data.path("results");
        if (!results.isArray()) {
            return List.of();
        }
        List<JsonNode> values = new ArrayList<>();
        results.forEach(values::add);
        return values;
    }

    private String serviceId(JsonNode rate) {
        if (rate == null || !rate.isObject()) {
            return null;
        }

        /*
         * The service-rates endpoint can return both:
         *
         * 1. the rate document's own _id, and
         * 2. the actual service referenced by that rate.
         *
         * Darb Assabil's calculate-shipping endpoint expects the service
         * ObjectId, not the service-rate document ObjectId. Prefer the
         * explicit service reference before falling back to the rate id.
         */
        String referencedServiceId = objectId(rate.get("service"));
        if (referencedServiceId != null) {
            return referencedServiceId;
        }

        String explicitServiceId = firstText(
                rate,
                "serviceId",
                "service_id",
                "servicePackageId",
                "servicePackage"
        );
        if (explicitServiceId != null) {
            return explicitServiceId;
        }

        /*
         * Some Darb responses expose only one id on the returned service
         * object. Keep this fallback for compatibility, but use it only after
         * checking all explicit service references.
         */
        return firstText(rate, "_id", "id");
    }

    private String objectId(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return null;
        }

        if (value.isTextual()) {
            String normalized = value.asText().trim();
            return normalized.isEmpty() ? null : normalized;
        }

        if (value.isObject()) {
            return firstText(
                    value,
                    "_id",
                    "id",
                    "serviceId"
            );
        }

        return null;
    }

    private String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = text(node, field);
            if (value != null) {
                return value;
            }
        }
        return null;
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

    private String normalizeCountryCode(String value) {
        return value == null ? null : value.toUpperCase();
    }

    private BigDecimal decimal(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isNumber() ? value.decimalValue() : null;
    }

    private Integer integer(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isIntegralNumber() ? value.intValue() : null;
    }

    private BigDecimal coordinate(JsonNode coordinates, int index) {
        if (coordinates == null || !coordinates.isArray() || coordinates.size() <= index) {
            return null;
        }
        JsonNode value = coordinates.get(index);
        return value != null && value.isNumber() ? value.decimalValue() : null;
    }

    private List<String> stringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item.isTextual() && !item.asText().isBlank()) {
                values.add(item.asText().trim());
            }
        }
        return List.copyOf(values);
    }

    private Duration cacheTtl() {
        Duration configured = properties.getReferenceCacheTtl();
        if (configured == null || configured.isNegative() || configured.isZero()) {
            return DEFAULT_CACHE_TTL;
        }
        return configured;
    }

    private DarbAssabilConnectionEntity authorizedConnection(
            Long merchantId,
            String authProviderSubject
    ) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        return connectionService.requireConnection(merchantId);
    }

    private record CachedReferenceData(
            Long connectionId,
            Long connectionVersion,
            DarbAssabilReferenceDataResponse response
    ) {
        boolean matches(DarbAssabilConnectionEntity connection, Instant now) {
            return connectionId.equals(connection.getId())
                    && java.util.Objects.equals(connectionVersion, connection.getVersion())
                    && response.expiresAt().isAfter(now);
        }
    }

    private record CachedCheckoutBranches(
            Long connectionId,
            Long connectionVersion,
            List<BranchOption> branches,
            Instant expiresAt
    ) {
        boolean matches(DarbAssabilConnectionEntity connection, Instant now) {
            return connectionId.equals(connection.getId())
                    && java.util.Objects.equals(connectionVersion, connection.getVersion())
                    && expiresAt.isAfter(now);
        }
    }
}