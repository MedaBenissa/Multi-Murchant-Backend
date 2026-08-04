package com.platform.name.Persistence.Entity.Store;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StorefrontRepository extends JpaRepository<StorefrontEntity, Long> {
    Optional<StorefrontEntity> findByMerchantId(Long merchantId);
}
