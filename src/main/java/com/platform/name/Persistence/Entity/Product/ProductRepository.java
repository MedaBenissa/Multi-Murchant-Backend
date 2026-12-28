package com.platform.name.Persistence.Entity.Product;

import com.platform.name.Domain.Product.ProductStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;

public interface ProductRepository extends JpaRepository<ProductEntity, Long> {
    @EntityGraph(attributePaths = {"images", "category"})
    Page<ProductEntity> findAllByMerchantId(Long merchantId, Pageable pageable);

    @EntityGraph(attributePaths = {"images", "category"})
    Optional<ProductEntity> findByIdAndMerchantId(Long productId, Long merchantId);

    long countByMerchantId(Long merchantId);

    long countByMerchantIdAndProductStatus(Long merchantId, ProductStatus productStatus);

    long countByMerchantIdAndProductStatusAndStockQuantity(
            Long merchantId,
            ProductStatus productStatus,
            Integer stockQuantity
    );

    long countByMerchantIdAndProductStatusAndStockQuantityBetween(
            Long merchantId,
            ProductStatus productStatus,
            Integer minimumStock,
            Integer maximumStock
    );

    List<ProductEntity> findTop5ByMerchantIdAndProductStatusAndStockQuantityLessThanEqualOrderByStockQuantityAscNameAsc(
            Long merchantId,
            ProductStatus productStatus,
            Integer maximumStock
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    SELECT product
    FROM ProductEntity product
    WHERE product.merchantId = :merchantId
      AND product.id IN :productIds
            ORDER BY product.id
""")
    List<ProductEntity> findAllByMerchantIdAndIdInForUpdate(@Param("merchantId") Long merchantId, @Param("productIds") Collection<Long> productIds);

    List<ProductEntity> findAllByMerchantIdAndIdIn(Long merchantId, Collection<Long> productIds);

    @EntityGraph(attributePaths = {"images", "category"})
    List<ProductEntity> findAllByMerchantIdAndProductStatusOrderByCreatedAtDesc(Long merchantId, ProductStatus productStatus);

    boolean existsByMerchantIdAndSlug(Long merchantId, String slug);
}
