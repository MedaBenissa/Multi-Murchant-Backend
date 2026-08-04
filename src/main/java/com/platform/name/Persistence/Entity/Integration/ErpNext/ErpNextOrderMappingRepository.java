package com.platform.name.Persistence.Entity.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ErpNextOrderMappingRepository extends JpaRepository<ErpNextOrderMappingEntity, Long> {
    Optional<ErpNextOrderMappingEntity> findByMerchantIdAndOrderId(Long merchantId, Long orderId);

    List<ErpNextOrderMappingEntity> findAllByMerchantIdAndSyncStatus(
            Long merchantId,
            ErpNextOrderSyncStatus status
    );

    boolean existsByMerchantIdAndSyncStatusIn(
            Long merchantId,
            Collection<ErpNextOrderSyncStatus> statuses
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<ErpNextOrderMappingEntity> findAllBySyncStatusInAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
            Collection<ErpNextOrderSyncStatus> statuses,
            Instant now,
            Pageable pageable
    );
}
