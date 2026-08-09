package com.platform.name.Domain.Store.StorefrontRR;

import java.util.List;

public record StorefrontCustomDomainOverviewResponse(
        String defaultStorefrontUrl,
        boolean providerConfigured,
        List<StorefrontCustomDomainResponse> domains
) {
}
