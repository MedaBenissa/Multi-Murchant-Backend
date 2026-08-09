package com.platform.name.Integration.ErpNext.EzonePay;

import com.platform.name.Buisness.Exceptions.Integration.EzonePayIntegrationException;
import com.platform.name.Config.EzonePay.EzonePayIntegrationProperties;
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
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

@Component
public class EzonePayClient {
    private static final Logger log = LoggerFactory.getLogger(EzonePayClient.class);

    private final ObjectMapper objectMapper;
    private final EzonePayIntegrationProperties properties;
    private final HttpClient httpClient;
    private final URI baseUri;

    public EzonePayClient(ObjectMapper objectMapper, EzonePayIntegrationProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.baseUri = validateBaseUri(properties.getBaseUrl());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public JsonNode paymentMethods(String apiKey) {
        return get("/LookUp/paymentMethods", apiKey, Map.of());
    }

    public JsonNode createPaymentLink(String apiKey, Object payload) {
        return post("/payment-link/new", apiKey, payload);
    }

    public JsonNode paymentLink(String apiKey, String paymentLinkId) {
        return get("/payment-link/" + identifier(paymentLinkId), apiKey, Map.of());
    }

    public JsonNode paymentLinkTransactions(String apiKey, String paymentLinkId, int pageNumber, int pageSize) {
        return get(
                "/payment-link/" + identifier(paymentLinkId) + "/transactions",
                apiKey,
                Map.of(
                        "PageNumber", Integer.toString(Math.max(1, pageNumber)),
                        "PageSize", Integer.toString(Math.max(1, Math.min(pageSize, 100)))
                )
        );
    }

    public JsonNode togglePaymentLink(String apiKey, String paymentLinkId) {
        return post("/payment-link/" + identifier(paymentLinkId) + "/toggle-status", apiKey, Map.of());
    }

    public JsonNode deletePaymentLink(String apiKey, String paymentLinkId) {
        return post("/payment-link/" + identifier(paymentLinkId) + "/delete", apiKey, Map.of());
    }

    public JsonNode subscribeWebhook(String apiKey, Object payload) {
        return post("/Webhook/subscribe", apiKey, payload);
    }

    public JsonNode subscriptions(String apiKey) {
        return get("/Webhook/subscriptions", apiKey, Map.of());
    }

    public JsonNode testWebhook(String apiKey, int event) {
        return post("/Webhook/test-event/" + event, apiKey, Map.of());
    }

    public JsonNode webhookEvents(String apiKey, int pageNumber, int pageSize) {
        return get(
                "/Webhook/events",
                apiKey,
                Map.of(
                        "PageNumber", Integer.toString(Math.max(1, pageNumber)),
                        "PageSize", Integer.toString(Math.max(1, Math.min(pageSize, 100)))
                )
        );
    }

    public JsonNode onlineTransaction(String apiKey, long transactionId) {
        if (transactionId <= 0) throw invalidIdentifier();
        return get("/payments/transactions/" + transactionId + "/online", apiKey, Map.of());
    }

    public JsonNode transactions(String apiKey, int pageNumber, int pageSize) {
        return get(
                "/payments/transactions",
                apiKey,
                Map.of(
                        "PageNumber", Integer.toString(Math.max(1, pageNumber)),
                        "PageSize", Integer.toString(Math.max(1, Math.min(pageSize, 100)))
                )
        );
    }

    private JsonNode get(String path, String apiKey, Map<String, String> query) {
        String queryString = encode(query);
        String fullPath = queryString.isBlank() ? path : path + "?" + queryString;
        HttpRequest request = authorizedRequest(fullPath, apiKey).GET().build();
        return send(request);
    }

    private JsonNode post(String path, String apiKey, Object payload) {
        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(payload);
        } catch (Exception exception) {
            throw failure(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "EZONE_PAY_SERIALIZATION_FAILED",
                    "The Ezone Pay request could not be prepared"
            );
        }
        HttpRequest request = authorizedRequest(path, apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return send(request);
    }

    private HttpRequest.Builder authorizedRequest(String pathAndQuery, String apiKey) {
        String key = normalizeApiKey(apiKey);
        return HttpRequest.newBuilder(endpoint(pathAndQuery))
                .timeout(properties.getRequestTimeout())
                .header("Accept", "application/json")
                .header("User-Agent", "MerchantPlatform-EzonePay/1.0")
                .header("X-API-Key", key);
    }

    private String normalizeApiKey(String apiKey) {
        String key = apiKey == null ? "" : apiKey.strip();

        // Copying secrets from dashboards, JSON, or password managers sometimes
        // adds wrapping quotes or invisible Unicode format characters. Ezone Pay
        // API keys use URL-safe characters, so those characters are never valid.
        if (key.length() >= 2 && ((key.startsWith("\"") && key.endsWith("\""))
                || (key.startsWith("'") && key.endsWith("'")))) {
            key = key.substring(1, key.length() - 1).strip();
        }
        key = key
                .replace("\uFEFF", "")
                .replace("\u200B", "")
                .replace("\u200C", "")
                .replace("\u200D", "")
                .replace("\u2060", "");

        if (key.isBlank() || key.length() > 512 || key.contains("\r") || key.contains("\n")
                || !key.matches("^epk_[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+$")) {
            throw failure(
                    HttpStatus.BAD_REQUEST,
                    "EZONE_PAY_INVALID_API_KEY",
                    "The Ezone Pay API key format is invalid. Paste the complete key without quotes."
            );
        }
        return key;
    }

    private JsonNode send(HttpRequest request) {
        try {
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream input = response.body()) {
                body = input.readNBytes(properties.getMaxResponseBytes() + 1);
            }
            if (body.length > properties.getMaxResponseBytes()) {
                throw failure(HttpStatus.BAD_GATEWAY, "EZONE_PAY_RESPONSE_TOO_LARGE", "Ezone Pay returned an oversized response");
            }

            int status = response.statusCode();
            if (status == 401) {
                log.warn("Ezone Pay rejected credentials (HTTP 401)");
                throw failure(
                        HttpStatus.BAD_REQUEST,
                        "EZONE_PAY_CREDENTIALS_REJECTED",
                        "Ezone Pay rejected the API key for the configured " + environmentName()
                                + " environment. Confirm that the key is active and belongs to this environment."
                );
            }
            if (status == 403) {
                throw failure(HttpStatus.BAD_REQUEST, "EZONE_PAY_SCOPE_REQUIRED", "The Ezone Pay API key does not have the required permissions");
            }
            if (status == 409) {
                throw failure(HttpStatus.CONFLICT, "EZONE_PAY_CONFLICT", "Ezone Pay rejected a duplicate request");
            }
            if (status == 429) {
                throw failure(HttpStatus.SERVICE_UNAVAILABLE, "EZONE_PAY_RATE_LIMITED", "Ezone Pay is temporarily rate limiting requests");
            }
            if (status < 200 || status >= 300) {
                log.warn("Ezone Pay request failed with HTTP {}", status);
                HttpStatus mapped = status >= 500 ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.UNPROCESSABLE_ENTITY;
                throw failure(mapped, "EZONE_PAY_REQUEST_FAILED", "Ezone Pay could not complete the request");
            }
            if (body.length == 0) return objectMapper.createObjectNode();
            return objectMapper.readTree(body);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "EZONE_PAY_REQUEST_INTERRUPTED", "The Ezone Pay request was interrupted");
        } catch (IOException exception) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "EZONE_PAY_UNAVAILABLE", "Ezone Pay is temporarily unavailable");
        }
    }

    private String environmentName() {
        String host = baseUri.getHost();
        if (host != null && (host.equalsIgnoreCase("test.ezonepay.ly")
                || host.toLowerCase(Locale.ROOT).startsWith("test."))) {
            return "test";
        }
        return "production";
    }

    private URI endpoint(String pathAndQuery) {
        String path = pathAndQuery == null ? "" : pathAndQuery.trim();
        if (!path.startsWith("/") || path.startsWith("//") || path.contains("\\")) {
            throw failure(HttpStatus.INTERNAL_SERVER_ERROR, "EZONE_PAY_INVALID_ENDPOINT", "The Ezone Pay endpoint is invalid");
        }
        return baseUri.resolve(path);
    }

    private URI validateBaseUri(URI value) {
        if (value == null || value.getScheme() == null || value.getHost() == null
                || !"https".equalsIgnoreCase(value.getScheme())
                || value.getUserInfo() != null || value.getFragment() != null) {
            throw new IllegalStateException("Ezone Pay base URL must be an HTTPS origin");
        }
        String normalized = value.toString().endsWith("/") ? value.toString() : value + "/";
        return URI.create(normalized);
    }

    private String identifier(String value) {
        String id = value == null ? "" : value.trim();
        if (!id.matches("[A-Za-z0-9_-]{1,100}")) throw invalidIdentifier();
        return id;
    }

    private EzonePayIntegrationException invalidIdentifier() {
        return failure(HttpStatus.BAD_REQUEST, "EZONE_PAY_INVALID_REMOTE_ID", "The Ezone Pay identifier is invalid");
    }

    private String encode(Map<String, String> query) {
        StringJoiner joiner = new StringJoiner("&");
        for (Map.Entry<String, String> entry : new LinkedHashMap<>(query).entrySet()) {
            joiner.add(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8)
                    + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }
        return joiner.toString();
    }

    private EzonePayIntegrationException failure(HttpStatus status, String code, String message) {
        return new EzonePayIntegrationException(status, code, message);
    }
}
