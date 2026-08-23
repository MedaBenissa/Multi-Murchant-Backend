package com.platform.name.Persistence.Entity.Product.Digital;

import com.platform.name.Domain.Product.DigitalCodeStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface DigitalProductCodeRepository extends JpaRepository<DigitalProductCodeEntity, Long> {
    long countByProduct_IdAndStatus(Long productId, DigitalCodeStatus status);

    long countByProduct_Id(Long productId);

    boolean existsByMerchantIdAndCodeHash(Long merchantId, String codeHash);

    List<DigitalProductCodeEntity> findAllByProduct_IdOrderByIdAsc(Long productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT code
            FROM DigitalProductCodeEntity code
            WHERE code.product.id = :productId
              AND code.status IN (
                com.platform.name.Domain.Product.DigitalCodeStatus.Available,
                com.platform.name.Domain.Product.DigitalCodeStatus.Revoked
              )
            ORDER BY code.id ASC
            """)
    List<DigitalProductCodeEntity> findReplaceableForUpdate(@Param("productId") Long productId);

    void deleteAllByProduct_Id(Long productId);

    List<DigitalProductCodeEntity> findAllByReservedOrderIdAndStatusOrderByIdAsc(Long orderId, DigitalCodeStatus status);

    List<DigitalProductCodeEntity> findAllByDeliveredOrderIdAndStatusOrderByIdAsc(Long orderId, DigitalCodeStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT code
            FROM DigitalProductCodeEntity code
            WHERE code.product.id = :productId
              AND code.status = com.platform.name.Domain.Product.DigitalCodeStatus.Available
            ORDER BY code.id ASC
            """)
    List<DigitalProductCodeEntity> findAvailableForUpdate(@Param("productId") Long productId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT code
            FROM DigitalProductCodeEntity code
            WHERE code.reservedOrderId = :orderId
              AND code.status = com.platform.name.Domain.Product.DigitalCodeStatus.Reserved
            ORDER BY code.id ASC
            """)
    List<DigitalProductCodeEntity> findReservedForOrderForUpdate(@Param("orderId") Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT code
            FROM DigitalProductCodeEntity code
            WHERE code.id IN :ids
              AND code.merchantId = :merchantId
            """)
    List<DigitalProductCodeEntity> findAllByIdsAndMerchantIdForUpdate(
            @Param("ids") Collection<Long> ids,
            @Param("merchantId") Long merchantId
    );
}
