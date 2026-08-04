package com.platform.name.Integration.ErpNext;

public record ErpNextOAuthToken(
        String accessToken,
        String refreshToken,
        long expiresInSeconds,
        String scope
) {
}
