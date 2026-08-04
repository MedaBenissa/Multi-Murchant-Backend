package com.platform.name.Persistence.Entity.Notification;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MerchantNotificationRepository
        extends JpaRepository<MerchantNotificationEntity, Long> {

    List<MerchantNotificationEntity>
    findAllByMerchantIdOrderByCreatedAtDesc(
            Long merchantId,
            Pageable pageable
    );

    Optional<MerchantNotificationEntity> findByIdAndMerchantId(
            Long id,
            Long merchantId
    );

    boolean existsByMerchantIdAndDedupeKey(
            Long merchantId,
            String dedupeKey
    );

    @Query("""
        SELECT notification.id
        FROM MerchantNotificationEntity notification
        WHERE notification.merchantId = :merchantId
    """)
    List<Long> findAllIdsByMerchantId(
            @Param("merchantId") Long merchantId
    );
}
