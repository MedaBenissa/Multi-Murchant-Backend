package com.platform.name.Integration.Cloudflare;

import com.platform.name.Buisness.Exceptions.Store.StorefrontDomainProviderException;
import com.platform.name.Config.Storefront.StorefrontDomainProperties;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Minimal server-side Cloudflare for SaaS client. Provider payloads and
 * credentials are deliberately never logged because they can contain
 * validation material and account-specific identifiers.
 */
@Component
@RequiredArgsConstructor
public class CloudflareCustomHostnameClient {
    private static final Logger log = LoggerFactory.getLogger(CloudflareCustomHostnameClient.class);
    private static final URI API_BASE = URI.create("https://api.cloudflare.com/client/v4/");

    private final HttpClient storefrontDomainHttpClient;
    private final ObjectMapper objectMapper;
    private final StorefrontDomainProperties properties;

    public ProviderHostname create(String hostname) {
        requireConfigured();
        JsonNode result = send("POST", collectionEndpoint(), Map.of(
                "hostname", hostname,
                "ssl", Map.of("type", "dv", "method", "http")
        ));
        return parse(result);
    }

    public ProviderHostname get(String providerHostnameId) {
        requireConfigured();
        return parse(send("GET", itemEndpoint(providerHostnameId), null));
    }

    /** Deleting a hostname which Cloudflare already removed is idempotently successful. */
    public void delete(String providerHostnameId) {
        requireConfigured();
        send("DELETE", itemEndpoint(providerHostnameId), null);
    }

    private JsonNode send(String method, URI endpoint, Object payload) {
        HttpRequest.Builder request = HttpRequest.newBuilder(endpoint)
                .timeout(properties.getRequestTimeout())
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + properties.getCloudflareApiToken())
                .header("User-Agent", "SmartMasar-CustomDomains/1.0");
        if (payload != null) {
            try {
                request.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofByteArray(objectMapper.writeValueAsBytes(payload)));
            } catch (Exception exception) {
                throw new StorefrontDomainProviderException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Custom domain hosting is temporarily unavailable. Please try again shortly.");
            }
        } else {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        }

        try {
            HttpResponse<InputStream> response = storefrontDomainHttpClient.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream input = response.body()) {
                body = input.readNBytes(properties.getMaxResponseBytes() + 1);
            }
            if (body.length > properties.getMaxResponseBytes()) {
                log.warn("Cloudflare custom-hostname response exceeded the configured size limit");
                throw unavailable();
            }
            if (response.statusCode() == 404 && "DELETE".equals(method)) return objectMapper.createObjectNode();
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                log.warn("Cloudflare custom-hostname credentials or scope were rejected (HTTP {})", response.statusCode());
                throw new StorefrontDomainProviderException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Custom domain hosting is temporarily unavailable. Please contact support.");
            }
            if (response.statusCode() == 429 || response.statusCode() >= 500) {
                log.warn("Cloudflare custom-hostname request was unavailable (HTTP {})", response.statusCode());
                throw unavailable();
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Cloudflare custom-hostname request was rejected (HTTP {})", response.statusCode());
                throw new StorefrontDomainProviderException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Cloudflare could not prepare this domain. Confirm the domain is not already connected and try again.");
            }
            JsonNode root = body.length == 0 ? objectMapper.createObjectNode() : objectMapper.readTree(body);
            if (!root.path("success").asBoolean(false)) {
                log.warn("Cloudflare custom-hostname API returned an unsuccessful response");
                throw new StorefrontDomainProviderException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Cloudflare could not prepare this domain. Confirm the domain is not already connected and try again.");
            }
            return root.path("result");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException exception) {
            log.warn("Cloudflare custom-hostname request could not be completed: {}", exception.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private ProviderHostname parse(JsonNode result) {
        String id = result.path("id").asText("").trim();
        String hostname = result.path("hostname").asText("").trim().toLowerCase();
        if (id.isBlank() || hostname.isBlank()) {
            log.warn("Cloudflare custom-hostname response did not contain a usable identifier");
            throw unavailable();
        }
        return new ProviderHostname(
                id,
                hostname,
                result.path("status").asText("pending").trim(),
                result.path("ssl").path("status").asText("pending").trim()
        );
    }

    private URI collectionEndpoint() {
        return API_BASE.resolve("zones/" + properties.getCloudflareZoneId().trim() + "/custom_hostnames");
    }

    private URI itemEndpoint(String id) {
        String normalized = id == null ? "" : id.trim();
        if (!normalized.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new StorefrontDomainProviderException(HttpStatus.BAD_REQUEST, "Custom domain was not found");
        }
        return API_BASE.resolve("zones/" + properties.getCloudflareZoneId().trim() + "/custom_hostnames/" + normalized);
    }

    private void requireConfigured() {
        if (!properties.isProviderConfigured()) {
            throw new StorefrontDomainProviderException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Custom domain hosting is not configured yet. Please try again later.");
        }
    }

    private StorefrontDomainProviderException unavailable() {
        return new StorefrontDomainProviderException(HttpStatus.SERVICE_UNAVAILABLE,
                "Custom domain hosting is temporarily unavailable. Please try again shortly.");
    }

    public record ProviderHostname(String id, String hostname, String status, String certificateStatus) {
        public boolean isActive() {
            return "active".equalsIgnoreCase(status) && "active".equalsIgnoreCase(certificateStatus);
        }

        public boolean hasFailed() {
            return "failed".equalsIgnoreCase(status) || "failed".equalsIgnoreCase(certificateStatus);
        }
    }
}
