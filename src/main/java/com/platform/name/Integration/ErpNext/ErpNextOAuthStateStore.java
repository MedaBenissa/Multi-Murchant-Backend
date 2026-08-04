package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOAuthStateEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOAuthStateRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class ErpNextOAuthStateStore {
    private final ErpNextOAuthStateRepository repository;

    public ErpNextOAuthStateStore(ErpNextOAuthStateRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ErpNextOAuthStateEntity save(ErpNextOAuthStateEntity state) {
        return repository.save(state);
    }

    @Transactional
    public ErpNextOAuthStateEntity claim(
            String stateHash,
            Long merchantId,
            String authProviderSubject,
            Instant now
    ) {
        ErpNextOAuthStateEntity state = repository.findByStateHash(stateHash)
                .orElseThrow(this::invalidState);

        if (!state.getMerchantId().equals(merchantId)
                || !state.getAuthProviderSubject().equals(authProviderSubject)
                || state.getExpiresAt().compareTo(now) <= 0
                || state.getConsumedAt() != null) {
            throw invalidState();
        }

        if (repository.consumeIfActive(stateHash, now) != 1) {
            throw invalidState();
        }
        state.setConsumedAt(now);
        return state;
    }

    private ErpNextIntegrationException invalidState() {
        return new ErpNextIntegrationException(
                HttpStatus.BAD_REQUEST,
                "INVALID_OAUTH_STATE",
                "The ERPNext connection request expired or was already used"
        );
    }
}
