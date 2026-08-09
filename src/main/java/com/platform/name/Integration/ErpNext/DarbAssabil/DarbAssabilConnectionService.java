package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import com.platform.name.Buisness.Store.StorefrontService;
import com.platform.name.Config.DarbAssabil.DarbAssabilIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionStatus;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.ConnectDarbAssabilRequest;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilConnectionResponse;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;

@Service
public class DarbAssabilConnectionService {
    private final DarbAssabilMerchantAccessService accessService;
    private final DarbAssabilIntegrationProperties properties;
    private final DarbAssabilClient client;
    private final DarbAssabilConnectionStore connectionStore;
    private final StorefrontService storefrontService;

    public DarbAssabilConnectionService(
            DarbAssabilMerchantAccessService accessService,
            DarbAssabilIntegrationProperties properties,
            DarbAssabilClient client,
            DarbAssabilConnectionStore connectionStore,
            StorefrontService storefrontService
    ) {
        this.accessService = accessService;
        this.properties = properties;
        this.client = client;
        this.connectionStore = connectionStore;
        this.storefrontService = storefrontService;
    }

    public DarbAssabilConnectionResponse connect(
            Long merchantId,
            String authProviderSubject,
            ConnectDarbAssabilRequest request
    ) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);

        String accountId = requiredTrimmed(request.accountId(), "Account ID is required");
        String apiKey = requiredTrimmed(request.apiKey(), "API key is required");
        String apiVersion = configuredApiVersion();
        URI baseUri = configuredBaseUri();

        client.verifyCredentials(new DarbAssabilCredentials(accountId, apiVersion, apiKey));

        DarbAssabilConnectionEntity connection = connectionStore.upsert(
                merchantId,
                baseUri,
                accountId,
                apiVersion,
                apiKey,
                Instant.now()
        );
        return toResponse(connection);
    }

    public DarbAssabilConnectionResponse getConnection(
            Long merchantId,
            String authProviderSubject
    ) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        return toResponse(requireConnection(merchantId));
    }

    public DarbAssabilConnectionResponse verify(
            Long merchantId,
            String authProviderSubject
    ) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        DarbAssabilConnectionEntity connection = requireConnection(merchantId);

        try {
            client.verifyCredentials(connectionStore.credentials(connection));
            return toResponse(connectionStore.markVerified(connection, Instant.now()));
        } catch (DarbAssabilIntegrationException exception) {
            DarbAssabilConnectionStatus status = "DARB_ASSABIL_CREDENTIALS_REJECTED".equals(exception.getErrorCode())
                    ? DarbAssabilConnectionStatus.InvalidCredentials
                    : DarbAssabilConnectionStatus.Unavailable;
            connectionStore.markFailure(
                    connection,
                    status,
                    exception.getErrorCode(),
                    exception.getReason()
            );
            throw exception;
        }
    }

    @Transactional
    public void disconnect(Long merchantId, String authProviderSubject) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        connectionStore.findForUpdate(merchantId)
                .orElseThrow(() -> new DarbAssabilIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "DARB_ASSABIL_NOT_CONNECTED",
                        "Darb Assabil is not connected for this merchant"
                ));
        storefrontService.unpublishAfterDarbAssabilDisconnect(merchantId);
        connectionStore.delete(merchantId);
    }

    DarbAssabilConnectionEntity requireConnection(Long merchantId) {
        return connectionStore.find(merchantId)
                .orElseThrow(() -> new DarbAssabilIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "DARB_ASSABIL_NOT_CONNECTED",
                        "Darb Assabil is not connected for this merchant"
                ));
    }

    private DarbAssabilConnectionResponse toResponse(DarbAssabilConnectionEntity connection) {
        return new DarbAssabilConnectionResponse(
                connection.getId(),
                connection.getMerchantId(),
                connection.getBaseUrl(),
                connection.getAccountId(),
                connection.getApiVersion(),
                connection.getStatus(),
                connection.getLastVerifiedAt(),
                connection.getLastErrorCode(),
                connection.getLastErrorMessage(),
                connection.getCreatedAt(),
                connection.getUpdatedAt()
        );
    }

    private URI configuredBaseUri() {
        URI value = properties.getBaseUrl();
        if (value == null) {
            throw configurationFailure();
        }
        return value;
    }

    private String configuredApiVersion() {
        String value = properties.getApiVersion();
        if (value == null || value.isBlank() || value.length() > 40) {
            throw configurationFailure();
        }
        return value.trim();
    }

    private String requiredTrimmed(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new DarbAssabilIntegrationException(HttpStatus.BAD_REQUEST, "INVALID_DARB_ASSABIL_REQUEST", message);
        }
        return value.trim();
    }

    private DarbAssabilIntegrationException configurationFailure() {
        return new DarbAssabilIntegrationException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "DARB_ASSABIL_NOT_CONFIGURED",
                "Darb Assabil integration is not configured"
        );
    }
}
