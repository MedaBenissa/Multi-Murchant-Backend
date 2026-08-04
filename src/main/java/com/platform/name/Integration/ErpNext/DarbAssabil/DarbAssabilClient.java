package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import com.platform.name.Config.DarbAssabil.DarbAssabilIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

@Component
public class DarbAssabilClient {
    private static final Logger log =
            LoggerFactory.getLogger(DarbAssabilClient.class);
    private static final String WALLET_METADATA_PATH = "/api/wallet/metadata";
    private static final String PUBLIC_BRANCHES_PATH = "/api/local/branches/public";
    private static final String PUBLIC_SERVICE_RATES_PATH = "/api/local/service/rates/public";
    private static final String CALCULATE_SHIPPING_PATH = "/api/local/shipments/calculate/shipping";
    private static final String CONTACTS_PATH = "/api/contacts";
    private static final String LOCAL_SHIPMENTS_PATH = "/api/local/shipments";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final DarbAssabilIntegrationProperties properties;
    private final URI baseUri;

    public DarbAssabilClient(
            ObjectMapper objectMapper,
            DarbAssabilIntegrationProperties properties
    ) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.baseUri = validateBaseUri(properties.getBaseUrl());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_2)
                .build();
    }

    public DarbAssabilApiResponse verifyCredentials(DarbAssabilCredentials credentials) {
        return walletMetadata(credentials);
    }

    public DarbAssabilApiResponse walletMetadata(DarbAssabilCredentials credentials) {
        return sendGet(WALLET_METADATA_PATH, credentials);
    }

    public DarbAssabilApiResponse publicBranches(
            DarbAssabilCredentials credentials,
            String remoteId,
            String search,
            int offset,
            int limit
    ) {
        String path = optionalRemoteId(PUBLIC_BRANCHES_PATH, remoteId);
        Map<String, String> query = listQuery(search, offset, limit);
        query.put("includeTotalCount", "true");
        return sendGet(path + "?" + encode(query), credentials);
    }

    public DarbAssabilApiResponse publicServiceRates(
            DarbAssabilCredentials credentials,
            String remoteId,
            String search,
            int offset,
            int limit
    ) {
        String path = optionalRemoteId(PUBLIC_SERVICE_RATES_PATH, remoteId);
        Map<String, String> query = listQuery(search, offset, limit);
        query.put("includeTotalCount", "true");
        return sendGet(path + "?" + encode(query), credentials);
    }

    public DarbAssabilApiResponse calculateShipping(
            DarbAssabilCredentials credentials,
            Object payload
    ) {
        return sendPost(
                CALCULATE_SHIPPING_PATH,
                credentials,
                payload,
                "DARB_ASSABIL_QUOTE_SERIALIZATION_FAILED",
                "Delivery price request could not be prepared"
        );
    }

    public DarbAssabilApiResponse createContact(
            DarbAssabilCredentials credentials,
            Object payload
    ) {
        return sendPost(
                CONTACTS_PATH,
                credentials,
                payload,
                "DARB_ASSABIL_CONTACT_SERIALIZATION_FAILED",
                "Darb Assabil contact request could not be prepared"
        );
    }

    public DarbAssabilApiResponse createLocalShipment(
            DarbAssabilCredentials credentials,
            Object payload
    ) {
        return sendPost(
                LOCAL_SHIPMENTS_PATH,
                credentials,
                payload,
                "DARB_ASSABIL_SHIPMENT_SERIALIZATION_FAILED",
                "Darb Assabil shipment request could not be prepared"
        );
    }

    public DarbAssabilApiResponse getLocalShipment(
            DarbAssabilCredentials credentials,
            String remoteShipmentId
    ) {
        String id = requireRemoteIdentifier(
                remoteShipmentId,
                "Shipment ID is required"
        );

        return sendGet(
                LOCAL_SHIPMENTS_PATH +
                        "/" +
                        id +
                        "?includeTotalCount=true",
                credentials
        );
    }

    public DarbAssabilApiResponse deleteLocalShipment(
            DarbAssabilCredentials credentials,
            String remoteShipmentId
    ) {
        String id = requireRemoteIdentifier(
                remoteShipmentId,
                "Shipment ID is required"
        );

        return sendDelete(
                LOCAL_SHIPMENTS_PATH +
                        "/" +
                        id,
                credentials
        );
    }

    private DarbAssabilApiResponse sendPost(
            String path,
            DarbAssabilCredentials credentials,
            Object payload,
            String serializationCode,
            String serializationMessage
    ) {
        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(payload);
        } catch (Exception exception) {
            throw remoteFailure(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    serializationCode,
                    serializationMessage
            );
        }

        HttpRequest request = authorizedRequest(path, credentials)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return parseApiResponse(send(request));
    }

    private DarbAssabilApiResponse sendGet(String pathAndQuery, DarbAssabilCredentials credentials) {
        HttpRequest request = authorizedRequest(pathAndQuery, credentials)
                .GET()
                .build();
        return parseApiResponse(send(request));
    }

    private DarbAssabilApiResponse sendDelete(
            String path,
            DarbAssabilCredentials credentials
    ) {
        HttpRequest request =
                authorizedRequest(path, credentials)
                        .DELETE()
                        .build();

        return parseApiResponse(send(request));
    }

    private HttpRequest.Builder authorizedRequest(
            String pathAndQuery,
            DarbAssabilCredentials credentials
    ) {
        return HttpRequest.newBuilder(endpoint(pathAndQuery))
                .timeout(properties.getRequestTimeout())
                .header("Accept", "application/json")
                .header("Authorization", "apikey " + requireHeaderValue(
                        credentials.apiKey(),
                        "API key is required",
                        4096
                ))
                .header("X-API-VERSION", requireHeaderValue(
                        credentials.apiVersion(),
                        "API version is required",
                        40
                ))
                .header("X-ACCOUNT-ID", requireHeaderValue(
                        credentials.accountId(),
                        "Account ID is required",
                        255
                ));
    }

    private JsonNode send(HttpRequest request) {
        try {
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream input = response.body()) {
                body = input.readNBytes(properties.getMaxResponseBytes() + 1);
            }

            if (body.length > properties.getMaxResponseBytes()) {
                throw remoteFailure(
                        HttpStatus.BAD_GATEWAY,
                        "DARB_ASSABIL_RESPONSE_TOO_LARGE",
                        "Darb Assabil returned a response that is too large"
                );
            }

            int status = response.statusCode();
            if (status == 401 || status == 403) {
                throw remoteFailure(
                        HttpStatus.BAD_REQUEST,
                        "DARB_ASSABIL_CREDENTIALS_REJECTED",
                        "Darb Assabil rejected the API key or account ID"
                );
            }
            if (status == 429) {
                throw remoteFailure(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "DARB_ASSABIL_RATE_LIMITED",
                        "Darb Assabil is temporarily rate limiting requests"
                );
            }
            if (status < 200 || status >= 300) {
                String detail = safeRemoteError(body);

                log.warn(
                        "Darb Assabil returned HTTP {} for {}: {}",
                        status,
                        request.uri().getPath(),
                        detail == null ? "No provider message" : detail
                );

                if (pickupDetailsRequired(detail)) {
                    throw remoteFailure(
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            "DARB_ASSABIL_PICKUP_DETAILS_REQUIRED",
                            "Complete the pickup details in the connected Darb Assabil account"
                    );
                }

                HttpStatus mappedStatus = status >= 500
                        ? HttpStatus.SERVICE_UNAVAILABLE
                        : HttpStatus.UNPROCESSABLE_ENTITY;

                throw remoteFailure(
                        mappedStatus,
                        "DARB_ASSABIL_REQUEST_FAILED",
                        detail == null
                                ? "Darb Assabil could not complete the shipping request"
                                : detail
                );
            }

            if (body.length == 0) {
                throw invalidResponse();
            }
            return objectMapper.readTree(body);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw remoteFailure(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "DARB_ASSABIL_REQUEST_INTERRUPTED",
                    "Darb Assabil request was interrupted"
            );
        } catch (IOException exception) {
            throw remoteFailure(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "DARB_ASSABIL_UNAVAILABLE",
                    "Darb Assabil is temporarily unavailable"
            );
        }
    }


    private boolean pickupDetailsRequired(String detail) {
        if (detail == null) {
            return false;
        }
        String normalized = detail.toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("pickup details")
                && normalized.contains("required");
    }

    private DarbAssabilApiResponse parseApiResponse(JsonNode root) {
        if (root == null || !root.isObject() || !root.has("status")) {
            throw invalidResponse();
        }
        boolean successful = root.path("status").asBoolean(false);
        if (!successful) {
            String message = firstMessage(root.path("messages"));
            throw remoteFailure(
                    HttpStatus.BAD_GATEWAY,
                    "DARB_ASSABIL_REMOTE_REJECTED",
                    message == null ? "Darb Assabil rejected the request" : message
            );
        }
        return new DarbAssabilApiResponse(
                true,
                nullSafe(root.get("data")),
                nullSafe(root.get("messages")),
                nullSafe(root.get("metadata"))
        );
    }

    private JsonNode nullSafe(JsonNode node) {
        return node == null ? objectMapper.getNodeFactory().nullNode() : node;
    }

    private Map<String, String> listQuery(String search, int offset, int limit) {
        Map<String, String> query = new LinkedHashMap<>();
        String normalizedSearch = search == null ? "" : search.trim();
        query.put(
                "search",
                normalizedSearch.substring(0, Math.min(normalizedSearch.length(), 200))
        );
        query.put("filters", "{}");
        query.put("offset", Integer.toString(Math.max(0, offset)));
        query.put("limit", Integer.toString(Math.max(1, Math.min(limit, 200))));
        return query;
    }

    private String requireRemoteIdentifier(
            String value,
            String message
    ) {
        if (value == null || value.isBlank()) {
            throw remoteFailure(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "DARB_ASSABIL_INVALID_REMOTE_ID",
                    message
            );
        }

        String normalized = value.trim();

        if (!normalized.matches("[A-Za-z0-9_-]{1,255}")) {
            throw remoteFailure(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "DARB_ASSABIL_INVALID_REMOTE_ID",
                    "Shipment ID contains unsupported characters"
            );
        }

        return normalized;
    }

    private String optionalRemoteId(String path, String remoteId) {
        if (remoteId == null || remoteId.isBlank()) {
            return path;
        }
        String value = remoteId.trim();
        if (!value.matches("[A-Za-z0-9_-]{1,255}")) {
            throw remoteFailure(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DARB_ASSABIL_REMOTE_ID",
                    "Invalid Darb Assabil remote identifier"
            );
        }
        return path + "/" + value;
    }

    private URI endpoint(String pathAndQuery) {
        if (pathAndQuery == null || !pathAndQuery.startsWith("/")) {
            throw new IllegalArgumentException("Darb Assabil endpoint must be absolute");
        }
        URI target = baseUri.resolve(pathAndQuery);
        if (!Objects.equals(baseUri.getHost(), target.getHost())
                || !Objects.equals(baseUri.getScheme(), target.getScheme())
                || baseUri.getPort() != target.getPort()
                || target.getUserInfo() != null) {
            throw remoteFailure(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DARB_ASSABIL_ENDPOINT",
                    "Invalid Darb Assabil endpoint"
            );
        }
        return target;
    }

    private URI validateBaseUri(URI configured) {
        if (configured == null
                || !configured.isAbsolute()
                || !"https".equalsIgnoreCase(configured.getScheme())
                || configured.getHost() == null
                || configured.getUserInfo() != null
                || configured.getQuery() != null
                || configured.getFragment() != null) {
            throw remoteFailure(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "DARB_ASSABIL_BASE_URL_NOT_CONFIGURED",
                    "Darb Assabil base URL is not configured correctly"
            );
        }
        String normalized = configured.toString().replaceAll("/+$", "");
        return URI.create(normalized + "/");
    }

    private String encode(Map<String, String> values) {
        StringJoiner result = new StringJoiner("&");
        values.forEach((key, value) -> result.add(urlEncode(key) + "=" + urlEncode(value)));
        return result.toString();
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private String safeRemoteError(byte[] body) {
        if (body == null || body.length == 0) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            String message = firstMessage(root.path("messages"));
            if (message != null) {
                return message;
            }
            JsonNode direct = root.get("message");
            if (direct != null && direct.isTextual()) {
                return sanitize(direct.asText());
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private String firstMessage(JsonNode messages) {
        if (messages == null || !messages.isArray()) {
            return null;
        }

        for (JsonNode item : messages) {
            String message = textual(item, "message");
            String location = textual(item, "location");
            String name = textual(item, "name");

            if (message == null) {
                continue;
            }

            StringBuilder detail = new StringBuilder(message);

            if (location != null) {
                detail.append(" [field: ")
                        .append(location)
                        .append(']');
            } else if (name != null) {
                detail.append(" [field: ")
                        .append(name)
                        .append(']');
            }

            return sanitize(detail.toString());
        }

        return null;
    }

    private String textual(
            JsonNode object,
            String field
    ) {
        if (object == null || !object.isObject()) {
            return null;
        }

        JsonNode value = object.get(field);

        if (value == null || !value.isTextual()) {
            return null;
        }

        return sanitize(value.asText());
    }

    private String sanitize(String value) {
        if (value == null) {
            return null;
        }
        String sanitized = value.replaceAll("<[^>]*>", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (sanitized.isBlank()) {
            return null;
        }
        return sanitized.substring(0, Math.min(sanitized.length(), 500));
    }

    private String requireHeaderValue(
            String value,
            String message,
            int maximumLength
    ) {
        if (value == null || value.isBlank()) {
            throw remoteFailure(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DARB_ASSABIL_CREDENTIALS",
                    message
            );
        }

        String normalized = value.trim();
        if (normalized.length() > maximumLength) {
            throw remoteFailure(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DARB_ASSABIL_CREDENTIALS",
                    "Darb Assabil credential value is too long"
            );
        }

        for (int index = 0; index < normalized.length(); index++) {
            char character = normalized.charAt(index);
            if (character <= 31 || character == 127) {
                throw remoteFailure(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_DARB_ASSABIL_CREDENTIALS",
                        "Darb Assabil credential value contains invalid characters"
                );
            }
        }
        return normalized;
    }

    private DarbAssabilIntegrationException invalidResponse() {
        return remoteFailure(
                HttpStatus.BAD_GATEWAY,
                "DARB_ASSABIL_INVALID_RESPONSE",
                "Darb Assabil returned an invalid response"
        );
    }

    private DarbAssabilIntegrationException remoteFailure(HttpStatus status, String code, String message) {
        return new DarbAssabilIntegrationException(status, code, message);
    }
}