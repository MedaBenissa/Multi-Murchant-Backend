package com.platform.name.Persistence.Entity.Integration.ErpNext;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface ErpNextOAuthStateRepository extends JpaRepository<ErpNextOAuthStateEntity, Long> {
    Optional<ErpNextOAuthStateEntity> findByStateHash(String stateHash);

    @Modifying
    @Query("""
        UPDATE ErpNextOAuthStateEntity state
        SET state.consumedAt = :consumedAt
        WHERE state.stateHash = :stateHash
          AND state.consumedAt IS NULL
          AND state.expiresAt > :consumedAt
        """)
    int consumeIfActive(@Param("stateHash") String stateHash, @Param("consumedAt") Instant consumedAt);
}
