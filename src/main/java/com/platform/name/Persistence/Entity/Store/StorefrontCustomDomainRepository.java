package com.platform.name.Persistence.Entity.Store;

import com.platform.name.Domain.Store.StorefrontCustomDomainStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StorefrontCustomDomainRepository extends JpaRepository<StorefrontCustomDomainEntity, Long> {
    List<StorefrontCustomDomainEntity> findAllByMerchantIdOrderByCreatedAtDesc(Long merchantId);
    Optional<StorefrontCustomDomainEntity> findByIdAndMerchantId(Long id, Long merchantId);
    Optional<StorefrontCustomDomainEntity> findByHostnameAndStatus(String hostname, StorefrontCustomDomainStatus status);
    boolean existsByHostname(String hostname);
    long countByMerchantId(Long merchantId);
}
