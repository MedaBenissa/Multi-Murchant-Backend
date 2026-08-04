package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOAuthStateEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOAuthStateRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ErpNextOAuthStateStoreTests {
    @Test
    void claimsAnActiveStateExactlyOnce() {
        ErpNextOAuthStateRepository repository = mock(ErpNextOAuthStateRepository.class);
        ErpNextOAuthStateStore store = new ErpNextOAuthStateStore(repository);
        Instant now = Instant.parse("2026-08-01T12:00:00Z");
        ErpNextOAuthStateEntity state = ErpNextOAuthStateEntity.builder()
                .stateHash("hash")
                .merchantId(7L)
                .authProviderSubject("clerk-user")
                .expiresAt(now.plusSeconds(60))
                .build();

        when(repository.findByStateHash("hash")).thenReturn(Optional.of(state));
        when(repository.consumeIfActive("hash", now)).thenReturn(1);

        ErpNextOAuthStateEntity claimed = store.claim("hash", 7L, "clerk-user", now);

        assertEquals(now, claimed.getConsumedAt());
        verify(repository).consumeIfActive("hash", now);
    }

    @Test
    void rejectsExpiredOrCrossMerchantStates() {
        ErpNextOAuthStateRepository repository = mock(ErpNextOAuthStateRepository.class);
        ErpNextOAuthStateStore store = new ErpNextOAuthStateStore(repository);
        Instant now = Instant.parse("2026-08-01T12:00:00Z");
        ErpNextOAuthStateEntity state = ErpNextOAuthStateEntity.builder()
                .stateHash("hash")
                .merchantId(7L)
                .authProviderSubject("clerk-user")
                .expiresAt(now.minusSeconds(1))
                .build();

        when(repository.findByStateHash("hash")).thenReturn(Optional.of(state));

        assertThrows(
                ErpNextIntegrationException.class,
                () -> store.claim("hash", 8L, "clerk-user", now)
        );
    }
}
