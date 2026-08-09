package com.platform.name.Persistence.Entity.Order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface DigitalDeliveryOtpChallengeRepository extends JpaRepository<DigitalDeliveryOtpChallengeEntity, Long> {
    Optional<DigitalDeliveryOtpChallengeEntity> findByOrder_Id(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select challenge from DigitalDeliveryOtpChallengeEntity challenge where challenge.order.id = :orderId")
    Optional<DigitalDeliveryOtpChallengeEntity> findByOrderIdForUpdate(@Param("orderId") Long orderId);
}
