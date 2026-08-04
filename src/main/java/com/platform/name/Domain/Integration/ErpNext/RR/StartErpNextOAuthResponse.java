package com.platform.name.Domain.Integration.ErpNext.RR;

import java.time.Instant;

public record StartErpNextOAuthResponse(
        String authorizationUrl,
        Instant expiresAt
) {
}
