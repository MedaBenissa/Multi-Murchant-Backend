package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;

@Service
public class DarbAssabilConnectionStore {
    private final DarbAssabilConnectionRepository repository;
    private final DarbAssabilSecretCipher cipher;

    public DarbAssabilConnectionStore(
            DarbAssabilConnectionRepository repository,
            DarbAssabilSecretCipher cipher
    ) {
        this.repository = repository;
        this.cipher = cipher;
    }

    @Transactional
    public DarbAssabilConnectionEntity upsert(
            Long merchantId,
            URI baseUri,
            String accountId,
            String apiVersion,
            String apiKey,
            Instant verifiedAt
    ) {
        DarbAssabilConnectionEntity connection = repository.findByMerchantId(merchantId)
                .orElseGet(() -> DarbAssabilConnectionEntity.builder().merchantId(merchantId).build());

        connection.setBaseUrl(baseUri.toString().replaceAll("/+$", ""));
        connection.setAccountId(accountId);
        connection.setApiVersion(apiVersion);
        connection.setEncryptedApiKey(cipher.encrypt(apiKey, apiKeyAad(merchantId)));
        connection.setStatus(DarbAssabilConnectionStatus.Connected);
        connection.setLastVerifiedAt(verifiedAt);
        connection.setLastErrorCode(null);
        connection.setLastErrorMessage(null);
        return repository.save(connection);
    }

    @Transactional(readOnly = true)
    public Optional<DarbAssabilConnectionEntity> find(Long merchantId) {
        return repository.findByMerchantId(merchantId);
    }

    @Transactional
    public Optional<DarbAssabilConnectionEntity> findForUpdate(Long merchantId) {
        return repository.findByMerchantIdForUpdate(merchantId);
    }

    @Transactional
    public DarbAssabilConnectionEntity markVerified(
            DarbAssabilConnectionEntity connection,
            Instant verifiedAt
    ) {
        connection.setStatus(DarbAssabilConnectionStatus.Connected);
        connection.setLastVerifiedAt(verifiedAt);
        connection.setLastErrorCode(null);
        connection.setLastErrorMessage(null);
        return repository.save(connection);
    }

    @Transactional
    public void markFailure(
            DarbAssabilConnectionEntity connection,
            DarbAssabilConnectionStatus status,
            String errorCode,
            String errorMessage
    ) {
        connection.setStatus(status);
        connection.setLastErrorCode(truncate(errorCode, 100));
        connection.setLastErrorMessage(truncate(errorMessage, 500));
        repository.save(connection);
    }

    @Transactional
    public void delete(Long merchantId) {
        repository.deleteByMerchantId(merchantId);
    }

    public DarbAssabilCredentials credentials(DarbAssabilConnectionEntity connection) {
        return new DarbAssabilCredentials(
                connection.getAccountId(),
                connection.getApiVersion(),
                cipher.decrypt(connection.getEncryptedApiKey(), apiKeyAad(connection.getMerchantId()))
        );
    }

    private String apiKeyAad(Long merchantId) {
        return "darb-assabil:" + merchantId + ":api-key";
    }

    private String truncate(String value, int maximumLength) {
        if (value == null) {
            return null;
        }
        return value.substring(0, Math.min(value.length(), maximumLength));
    }
}
