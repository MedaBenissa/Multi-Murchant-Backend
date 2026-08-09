package com.platform.name.Domain.Store;

/**
 * A domain never routes a storefront until the provider has verified control
 * of it. PendingConfiguration is intentionally safe while Cloudflare for SaaS
 * is not connected in a deployment.
 */
public enum StorefrontCustomDomainStatus {
    PendingConfiguration,
    PendingVerification,
    Active,
    Failed
}
