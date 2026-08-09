package com.platform.name.Persistence.Entity.Payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrderPaymentProofRepository extends JpaRepository<OrderPaymentProofEntity, Long> {
    Optional<OrderPaymentProofEntity> findByOrderIdAndMerchantId(Long orderId, Long merchantId);

    @Query("""
            select
                proof.originalFileName as originalFileName,
                proof.contentType as contentType,
                proof.fileSize as fileSize,
                proof.uploadedAt as uploadedAt,
                proof.reviewedAt as reviewedAt
            from OrderPaymentProofEntity proof
            where proof.orderId = :orderId
              and proof.merchantId = :merchantId
            """)
    Optional<OrderPaymentProofMetadataProjection> findMetadataByOrderIdAndMerchantId(
            @Param("orderId") Long orderId,
            @Param("merchantId") Long merchantId
    );

    boolean existsByOrderIdAndMerchantId(Long orderId, Long merchantId);
}
