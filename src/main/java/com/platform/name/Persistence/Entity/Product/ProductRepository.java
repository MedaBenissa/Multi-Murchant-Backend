package com.platform.name.Persistence.Entity.Product;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProductRepository extends JpaRepository<ProductEntity, Long> {
    Page<ProductEntity> findAllByMerchantId(Long merchantId, Pageable pageable);

    Optional<ProductEntity> findByIdAndMerchantId(Long productId, Long merchantId);

    long countByMerchantId(Long merchantId);
}
