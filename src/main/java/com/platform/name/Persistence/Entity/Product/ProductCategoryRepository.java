package com.platform.name.Persistence.Entity.Product;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProductCategoryRepository extends JpaRepository<ProductCategoryEntity, Long> {
    List<ProductCategoryEntity> findAllByMerchantIdOrderByNameAsc(Long merchantId);

    Optional<ProductCategoryEntity> findByMerchantIdAndNormalizedName(Long merchantId, String normalizedName);
}
