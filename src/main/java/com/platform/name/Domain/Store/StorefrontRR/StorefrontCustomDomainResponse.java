package com.platform.name.Domain.Store.StorefrontRR;

import com.platform.name.Domain.Store.StorefrontCustomDomainStatus;

import java.time.Instant;

public record StorefrontCustomDomainResponse(
        Long id,
        String hostname,
        StorefrontCustomDomainStatus status,
        String verificationTarget,
        Instant verifiedAt,
        Instant createdAt
) {
}
