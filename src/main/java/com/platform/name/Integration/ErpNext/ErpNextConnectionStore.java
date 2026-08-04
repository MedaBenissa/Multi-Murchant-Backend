package com.platform.name.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextConnectionStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;

@Service
public class ErpNextConnectionStore {
    private final ErpNextConnectionRepository repository;
    private final ErpNextSecretCipher cipher;

    public ErpNextConnectionStore(ErpNextConnectionRepository repository, ErpNextSecretCipher cipher) {
        this.repository = repository;
        this.cipher = cipher;
    }

    @Transactional
    public ErpNextConnectionEntity upsert(
            Long merchantId,
            URI baseUri,
            String clientId,
            ErpNextOAuthToken token,
            ErpNextRemoteProfile profile,
            Instant verifiedAt
    ) {
        ErpNextConnectionEntity connection = repository.findByMerchantId(merchantId)
                .orElseGet(() -> ErpNextConnectionEntity.builder().merchantId(merchantId).build());

        connection.setBaseUrl(baseUri.toString());
        connection.setOauthClientId(clientId);
        connection.setEncryptedAccessToken(cipher.encrypt(token.accessToken(), accessTokenAad(merchantId)));

        String refreshToken = token.refreshToken();
        if (refreshToken != null && !refreshToken.isBlank()) {
            connection.setEncryptedRefreshToken(cipher.encrypt(refreshToken, refreshTokenAad(merchantId)));
        }

        connection.setAccessTokenExpiresAt(verifiedAt.plusSeconds(token.expiresInSeconds()));
        connection.setGrantedScope(token.scope());
        connection.setRemoteUserId(profile.subject());
        connection.setRemoteUserEmail(profile.email());
        connection.setRemoteUserName(profile.name());
        connection.setStatus(ErpNextConnectionStatus.Connected);
        connection.setLastVerifiedAt(verifiedAt);
        return repository.save(connection);
    }

    @Transactional(readOnly = true)
    public Optional<ErpNextConnectionEntity> find(Long merchantId) {
        return repository.findByMerchantId(merchantId);
    }

    @Transactional
    public ErpNextConnectionEntity updateTokens(
            ErpNextConnectionEntity connection,
            ErpNextOAuthToken token,
            String fallbackRefreshToken,
            Instant refreshedAt
    ) {
        Long merchantId = connection.getMerchantId();
        connection.setEncryptedAccessToken(cipher.encrypt(token.accessToken(), accessTokenAad(merchantId)));

        String refreshToken = token.refreshToken() == null || token.refreshToken().isBlank()
                ? fallbackRefreshToken
                : token.refreshToken();
        connection.setEncryptedRefreshToken(cipher.encrypt(refreshToken, refreshTokenAad(merchantId)));
        connection.setAccessTokenExpiresAt(refreshedAt.plusSeconds(token.expiresInSeconds()));
        connection.setGrantedScope(token.scope() == null ? connection.getGrantedScope() : token.scope());
        connection.setStatus(ErpNextConnectionStatus.Connected);
        connection.setLastVerifiedAt(refreshedAt);
        return repository.save(connection);
    }

    @Transactional
    public void markReauthenticationRequired(ErpNextConnectionEntity connection) {
        connection.setStatus(ErpNextConnectionStatus.ReauthenticationRequired);
        repository.save(connection);
    }

    @Transactional
    public void markSynced(ErpNextConnectionEntity connection, Instant syncedAt) {
        connection.setLastSyncAt(syncedAt);
        repository.save(connection);
    }

    @Transactional
    public ErpNextConnectionEntity updateConfiguration(
            ErpNextConnectionEntity connection,
            String company,
            String warehouse,
            String paymentMode,
            String receivingAccount,
            String receivingAccountCurrency
    ) {
        connection.setSelectedCompany(company);
        connection.setSelectedWarehouse(warehouse);
        connection.setSelectedPaymentMode(paymentMode);
        connection.setSelectedReceivingAccount(receivingAccount);
        connection.setSelectedReceivingAccountCurrency(receivingAccountCurrency);
        return repository.save(connection);
    }

    @Transactional
    public void delete(Long merchantId) {
        repository.deleteByMerchantId(merchantId);
    }

    public String decryptAccessToken(ErpNextConnectionEntity connection) {
        return cipher.decrypt(connection.getEncryptedAccessToken(), accessTokenAad(connection.getMerchantId()));
    }

    public String decryptRefreshToken(ErpNextConnectionEntity connection) {
        if (connection.getEncryptedRefreshToken() == null) {
            return null;
        }
        return cipher.decrypt(connection.getEncryptedRefreshToken(), refreshTokenAad(connection.getMerchantId()));
    }

    private String accessTokenAad(Long merchantId) {
        return "erpnext:" + merchantId + ":access-token";
    }

    private String refreshTokenAad(Long merchantId) {
        return "erpnext:" + merchantId + ":refresh-token";
    }
}
