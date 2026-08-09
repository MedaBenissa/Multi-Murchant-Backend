package com.platform.name.Config.Storefront;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "platform.storefront-domains")
public class StorefrontDomainProperties {
    /** The shared storefront base domain, without protocol or wildcard. */
    private String baseDomain = "smartmasar.net";
    /** Set true only after Cloudflare for SaaS and its fallback origin are live. */
    private boolean providerConfigured;

    public String getBaseDomain() { return baseDomain; }
    public void setBaseDomain(String baseDomain) { this.baseDomain = baseDomain; }
    public boolean isProviderConfigured() { return providerConfigured; }
    public void setProviderConfigured(boolean providerConfigured) { this.providerConfigured = providerConfigured; }
}
