package com.platform.name.Persistence.Entity.Subscription;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.*;

public interface SubscriptionEzonePaymentIntentRepository extends JpaRepository<SubscriptionEzonePaymentIntentEntity, Long> {
    List<SubscriptionEzonePaymentIntentEntity> findByExpiresAtAfterOrderByCreatedAtAsc(Instant expiresAt);
    List<SubscriptionEzonePaymentIntentEntity> findByExpiresAtBefore(Instant expiresAt);
    Optional<SubscriptionEzonePaymentIntentEntity> findFirstByMerchantIdAndExpiresAtAfterOrderByCreatedAtDesc(Long merchantId, Instant expiresAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select intent from SubscriptionEzonePaymentIntentEntity intent where intent.id = :id")
    Optional<SubscriptionEzonePaymentIntentEntity> findByIdForUpdate(@Param("id") Long id);
}
