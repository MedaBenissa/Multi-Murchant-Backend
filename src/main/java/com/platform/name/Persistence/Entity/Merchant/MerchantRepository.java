package com.platform.name.Persistence.Entity.Merchant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MerchantRepository extends JpaRepository<MerchantEntity, Long> {
    boolean existsBySlugIgnoreCase(String slug);
    Optional<MerchantEntity> findBySlugIgnoreCase(String slug);
}
