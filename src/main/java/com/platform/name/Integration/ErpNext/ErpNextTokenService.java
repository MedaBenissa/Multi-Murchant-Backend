package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;

@Service
public class ErpNextTokenService {
    private final ErpNextClient client;
    private final ErpNextConnectionStore connectionStore;

    public ErpNextTokenService(ErpNextClient client, ErpNextConnectionStore connectionStore) {
        this.client = client;
        this.connectionStore = connectionStore;
    }

    public String validAccessToken(ErpNextConnectionEntity connection) {
        Instant now = Instant.now();
        if (connection.getAccessTokenExpiresAt() == null
                || connection.getAccessTokenExpiresAt().isAfter(now.plusSeconds(60))) {
            return connectionStore.decryptAccessToken(connection);
        }

        String refreshToken = connectionStore.decryptRefreshToken(connection);
        if (refreshToken == null || refreshToken.isBlank()) {
            connectionStore.markReauthenticationRequired(connection);
            throw reauthenticationRequired();
        }

        try {
            ErpNextOAuthToken refreshed = client.refreshAccessToken(
                    URI.create(connection.getBaseUrl()),
                    connection.getOauthClientId(),
                    refreshToken
            );
            connectionStore.updateTokens(connection, refreshed, refreshToken, now);
            return refreshed.accessToken();
        } catch (ErpNextIntegrationException exception) {
            if ("ERPNEXT_AUTHORIZATION_FAILED".equals(exception.getErrorCode())) {
                connectionStore.markReauthenticationRequired(connection);
                throw reauthenticationRequired();
            }
            throw exception;
        }
    }

    private ErpNextIntegrationException reauthenticationRequired() {
        return new ErpNextIntegrationException(
                HttpStatus.CONFLICT,
                "ERPNEXT_REAUTHENTICATION_REQUIRED",
                "Reconnect ERPNext to continue synchronization"
        );
    }
}
