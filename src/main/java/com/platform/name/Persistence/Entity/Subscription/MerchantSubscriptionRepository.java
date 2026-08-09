package com.platform.name.Persistence.Entity.Subscription;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface MerchantSubscriptionRepository extends JpaRepository<MerchantSubscriptionEntity, Long> {
    Optional<MerchantSubscriptionEntity> findByMerchantId(Long merchantId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select subscription from MerchantSubscriptionEntity subscription where subscription.merchantId = :merchantId")
    Optional<MerchantSubscriptionEntity> findByMerchantIdForUpdate(@Param("merchantId") Long merchantId);
}
