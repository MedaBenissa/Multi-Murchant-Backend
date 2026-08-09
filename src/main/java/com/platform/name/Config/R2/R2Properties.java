package com.platform.name.Config.R2;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties(prefix = "cloudflare.r2")
public record R2Properties(
        String endpoint,
        String accessKeyId,
        String secretAccessKey,
        String bucketName,
        String publicBaseUrl,
        String privateBucketName
) {

    public R2Properties {
        endpoint = requireValue(endpoint, "cloudflare.r2.endpoint");
        accessKeyId = requireValue(accessKeyId, "cloudflare.r2.access-key-id");
        secretAccessKey = requireValue(secretAccessKey, "cloudflare.r2.secret-access-key");
        bucketName = requireValue(bucketName, "cloudflare.r2.bucket-name");
        publicBaseUrl = removeTrailingSlash(requireValue(publicBaseUrl, "cloudflare.r2.public-base-url"));
        privateBucketName = privateBucketName == null ? "" : privateBucketName.trim();
    }

    public URI endpointUri() {
        return URI.create(endpoint);
    }

    public String publicObjectUrl(String objectKey) {
        return publicBaseUrl + "/" + objectKey;
    }

    public String requirePrivateBucketName() {
        return requireValue(privateBucketName, "cloudflare.r2.private-bucket-name");
    }

    private static String requireValue(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required configuration property: " + propertyName);
        }

        return value.trim();
    }

    private static String removeTrailingSlash(String value) {
        return value.replaceAll("/+$", "");
    }
}
