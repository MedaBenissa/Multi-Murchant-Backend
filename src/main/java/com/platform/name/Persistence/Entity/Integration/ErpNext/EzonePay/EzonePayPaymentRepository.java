package com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayPaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EzonePayPaymentRepository extends JpaRepository<EzonePayPaymentEntity, Long> {
    Optional<EzonePayPaymentEntity> findByOrderId(Long orderId);
    Optional<EzonePayPaymentEntity> findByOrderIdAndMerchantId(Long orderId, Long merchantId);
    Optional<EzonePayPaymentEntity> findByOrderReference(String orderReference);
    Optional<EzonePayPaymentEntity> findByRemoteTransactionId(Long remoteTransactionId);
    boolean existsByMerchantIdAndStatusIn(
            Long merchantId,
            Collection<EzonePayPaymentStatus> statuses
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM EzonePayPaymentEntity p WHERE p.id = :id")
    Optional<EzonePayPaymentEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM EzonePayPaymentEntity p WHERE p.orderId = :orderId AND p.merchantId = :merchantId")
    Optional<EzonePayPaymentEntity> findByOrderIdAndMerchantIdForUpdate(
            @Param("orderId") Long orderId,
            @Param("merchantId") Long merchantId
    );

    List<EzonePayPaymentEntity> findByStatusInOrderByCreatedAtAsc(
            Collection<EzonePayPaymentStatus> statuses,
            Pageable pageable
    );

    List<EzonePayPaymentEntity> findByMerchantIdAndStatusInOrderByCreatedAtAsc(
            Long merchantId,
            Collection<EzonePayPaymentStatus> statuses,
            Pageable pageable
    );

    List<EzonePayPaymentEntity> findByStatusInAndExpiresAtBeforeOrderByExpiresAtAsc(
            Collection<EzonePayPaymentStatus> statuses,
            Instant expiresAt,
            Pageable pageable
    );
}
