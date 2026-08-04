package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Config.ErpNext.ErpNextIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.RR.CompleteErpNextOAuthRequest;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextConnectionResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.StartErpNextOAuthRequest;
import com.platform.name.Domain.Integration.ErpNext.RR.StartErpNextOAuthResponse;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOAuthStateEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

@Service
public class ErpNextOAuthService {
    private final ErpNextMerchantAccessService accessService;
    private final ErpNextSiteValidator siteValidator;
    private final ErpNextIntegrationProperties properties;
    private final ErpNextSecretCipher cipher;
    private final ErpNextOAuthStateStore stateStore;
    private final ErpNextClient client;
    private final ErpNextConnectionStore connectionStore;
    private final SecureRandom secureRandom = new SecureRandom();

    public ErpNextOAuthService(
            ErpNextMerchantAccessService accessService,
            ErpNextSiteValidator siteValidator,
            ErpNextIntegrationProperties properties,
            ErpNextSecretCipher cipher,
            ErpNextOAuthStateStore stateStore,
            ErpNextClient client,
            ErpNextConnectionStore connectionStore
    ) {
        this.accessService = accessService;
        this.siteValidator = siteValidator;
        this.properties = properties;
        this.cipher = cipher;
        this.stateStore = stateStore;
        this.client = client;
        this.connectionStore = connectionStore;
    }

    public StartErpNextOAuthResponse start(
            Long merchantId,
            String authProviderSubject,
            StartErpNextOAuthRequest request
    ) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);

        URI baseUri = siteValidator.normalizeAndValidate(request.baseUrl());
        String clientId = requireClientId();
        URI redirectUri = requireRedirectUri();
        String state = randomUrlToken(32);
        String stateHash = sha256Hex(state);
        String codeVerifier = randomUrlToken(64);
        String codeChallenge = base64Url(sha256(codeVerifier.getBytes(StandardCharsets.US_ASCII)));
        Instant expiresAt = Instant.now().plus(properties.getOauthStateTtl());

        ErpNextOAuthStateEntity oauthState = ErpNextOAuthStateEntity.builder()
                .stateHash(stateHash)
                .merchantId(merchantId)
                .authProviderSubject(authProviderSubject)
                .baseUrl(baseUri.toString())
                .oauthClientId(clientId)
                .redirectUri(redirectUri.toString())
                .encryptedCodeVerifier(cipher.encrypt(codeVerifier, verifierAad(stateHash)))
                .expiresAt(expiresAt)
                .build();
        stateStore.save(oauthState);

        URI authorizationUri = client.authorizationUri(
                baseUri,
                clientId,
                state,
                codeChallenge,
                redirectUri
        );
        return new StartErpNextOAuthResponse(authorizationUri.toString(), expiresAt);
    }

    public ErpNextConnectionResponse complete(
            Long merchantId,
            String authProviderSubject,
            CompleteErpNextOAuthRequest request
    ) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);

        String stateHash = sha256Hex(request.state());
        Instant now = Instant.now();
        ErpNextOAuthStateEntity state = stateStore.claim(stateHash, merchantId, authProviderSubject, now);
        URI baseUri = siteValidator.normalizeAndValidate(state.getBaseUrl());
        URI redirectUri = URI.create(state.getRedirectUri());
        String codeVerifier = cipher.decrypt(state.getEncryptedCodeVerifier(), verifierAad(stateHash));

        ErpNextOAuthToken token = client.exchangeAuthorizationCode(
                baseUri,
                state.getOauthClientId(),
                redirectUri,
                request.code(),
                codeVerifier
        );
        ErpNextRemoteProfile profile = client.fetchProfile(baseUri, token.accessToken());
        validateIssuer(baseUri, profile.issuer());

        ErpNextConnectionEntity connection = connectionStore.upsert(
                merchantId,
                baseUri,
                state.getOauthClientId(),
                token,
                profile,
                now
        );
        return toResponse(connection);
    }

    public ErpNextConnectionResponse getConnection(Long merchantId, String authProviderSubject) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        ErpNextConnectionEntity connection = connectionStore.find(merchantId)
                .orElseThrow(() -> new ErpNextIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "ERPNEXT_NOT_CONNECTED",
                        "ERPNext is not connected for this merchant"
                ));
        return toResponse(connection);
    }

    public void disconnect(Long merchantId, String authProviderSubject) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        ErpNextConnectionEntity connection = connectionStore.find(merchantId)
                .orElseThrow(() -> new ErpNextIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "ERPNEXT_NOT_CONNECTED",
                        "ERPNext is not connected for this merchant"
                ));

        String token = connectionStore.decryptAccessToken(connection);
        client.revokeToken(URI.create(connection.getBaseUrl()), token);
        connectionStore.delete(merchantId);
    }

    private void validateIssuer(URI baseUri, String issuer) {
        if (issuer == null || issuer.isBlank()) {
            throw invalidProfile();
        }
        URI normalizedIssuer = siteValidator.normalizeAndValidate(issuer);
        if (!normalizedIssuer.equals(baseUri)) {
            throw invalidProfile();
        }
    }

    private ErpNextConnectionResponse toResponse(ErpNextConnectionEntity connection) {
        return new ErpNextConnectionResponse(
                connection.getId(),
                connection.getMerchantId(),
                connection.getBaseUrl(),
                connection.getStatus(),
                connection.getRemoteUserEmail(),
                connection.getRemoteUserName(),
                connection.getSelectedCompany(),
                connection.getSelectedWarehouse(),
                connection.getSelectedPaymentMode(),
                connection.getSelectedReceivingAccount(),
                connection.getAccessTokenExpiresAt(),
                connection.getLastVerifiedAt(),
                connection.getLastSyncAt(),
                connection.getCreatedAt(),
                connection.getUpdatedAt()
        );
    }

    private String randomUrlToken(int byteCount) {
        byte[] bytes = new byte[byteCount];
        secureRandom.nextBytes(bytes);
        return base64Url(bytes);
    }

    private String base64Url(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String sha256Hex(String value) {
        return java.util.HexFormat.of().formatHex(sha256(value.getBytes(StandardCharsets.UTF_8)));
    }

    private String verifierAad(String stateHash) {
        return "erpnext:oauth-state:" + stateHash;
    }

    private String requireClientId() {
        String clientId = properties.getOauthClientId();
        if (clientId == null || clientId.isBlank() || clientId.length() > 255) {
            throw new ErpNextIntegrationException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ERPNEXT_OAUTH_NOT_CONFIGURED",
                    "ERPNext OAuth is not configured"
            );
        }
        return clientId.trim();
    }

    private URI requireRedirectUri() {
        URI redirectUri = properties.getOauthRedirectUri();
        if (redirectUri == null || !redirectUri.isAbsolute()) {
            throw new ErpNextIntegrationException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ERPNEXT_OAUTH_NOT_CONFIGURED",
                    "ERPNext OAuth is not configured"
            );
        }
        return redirectUri;
    }

    private ErpNextIntegrationException invalidProfile() {
        return new ErpNextIntegrationException(
                HttpStatus.BAD_GATEWAY,
                "ERPNEXT_ISSUER_MISMATCH",
                "ERPNext returned an invalid identity response"
        );
    }
}
