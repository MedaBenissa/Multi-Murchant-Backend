package com.platform.name.Persistence.Entity.Product;

import com.platform.name.Domain.Product.ProductStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<ProductEntity, Long> {
    Page<ProductEntity> findAllByMerchantId(Long merchantId, Pageable pageable);

    Optional<ProductEntity> findByIdAndMerchantId(Long productId, Long merchantId);

    long countByMerchantId(Long merchantId);

    List<ProductEntity> findAllByMerchantIdAndIdIn(Long merchantId, Collection<Long> productIds);

    @Query("""
    SELECT product
    FROM ProductEntity product
    WHERE product.merchantId = :merchantId
      AND product.id IN :productIds
""")
    List<ProductEntity> findAllByMerchantIdAndIdInForUpdate(@Param("merchantId") Long merchantId, @Param("productIds") Collection<Long> productIds);

    @EntityGraph(attributePaths = "images")
    List<ProductEntity> findAllByMerchantIdAndProductStatusOrderByCreatedAtDesc(Long merchantId, ProductStatus productStatus);

    boolean existsByMerchantIdAndSlug(Long merchantId, String slug);
}
