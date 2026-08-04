package com.platform.name.Persistence.Entity.Notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface MerchantNotificationReadRepository
        extends JpaRepository<MerchantNotificationReadEntity, Long> {

    boolean existsByNotificationIdAndUserId(
            Long notificationId,
            Long userId
    );

    List<MerchantNotificationReadEntity>
    findAllByNotificationIdInAndUserId(
            Collection<Long> notificationIds,
            Long userId
    );

    @Query("""
        SELECT COUNT(notification)
        FROM MerchantNotificationEntity notification
        WHERE notification.merchantId = :merchantId
          AND NOT EXISTS (
              SELECT readReceipt.id
              FROM MerchantNotificationReadEntity readReceipt
              WHERE readReceipt.notificationId = notification.id
                AND readReceipt.userId = :userId
          )
    """)
    long countUnread(
            @Param("merchantId") Long merchantId,
            @Param("userId") Long userId
    );
}
