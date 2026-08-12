package com.platform.name.Config.Storefront;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "platform.storefront-domains")
public class StorefrontDomainProperties {
    /** The shared storefront base domain, without protocol or wildcard. */
    private String baseDomain = "smartmasar.net";
    /** Cloudflare API token with access limited to custom hostnames for this zone. */
    private String cloudflareApiToken;
    /** The Cloudflare zone that owns the Cloudflare for SaaS configuration. */
    private String cloudflareZoneId;
    /** The stable CNAME target merchants point their own hostname to. */
    private String cnameTarget;
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration requestTimeout = Duration.ofSeconds(10);
    private int maxResponseBytes = 1_048_576;

    public String getBaseDomain() { return baseDomain; }
    public void setBaseDomain(String baseDomain) { this.baseDomain = baseDomain; }
    public String getCloudflareApiToken() { return cloudflareApiToken; }
    public void setCloudflareApiToken(String cloudflareApiToken) { this.cloudflareApiToken = cloudflareApiToken; }
    public String getCloudflareZoneId() { return cloudflareZoneId; }
    public void setCloudflareZoneId(String cloudflareZoneId) { this.cloudflareZoneId = cloudflareZoneId; }
    public String getCnameTarget() { return cnameTarget; }
    public void setCnameTarget(String cnameTarget) { this.cnameTarget = cnameTarget; }
    public Duration getConnectTimeout() { return connectTimeout; }
    public void setConnectTimeout(Duration connectTimeout) { this.connectTimeout = connectTimeout; }
    public Duration getRequestTimeout() { return requestTimeout; }
    public void setRequestTimeout(Duration requestTimeout) { this.requestTimeout = requestTimeout; }
    public int getMaxResponseBytes() { return maxResponseBytes; }
    public void setMaxResponseBytes(int maxResponseBytes) { this.maxResponseBytes = maxResponseBytes; }

    public boolean isProviderConfigured() {
        return hasText(cloudflareApiToken)
                && cloudflareZoneId != null
                && cloudflareZoneId.trim().matches("[A-Fa-f0-9]{32}")
                && hasText(cnameTarget);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
