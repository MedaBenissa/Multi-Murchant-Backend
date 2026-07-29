package com.platform.name.Persistence.Entity.Merchant;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MerchantRepository extends JpaRepository<MerchantEntity, Long> {
    boolean existsBySlugIgnoreCase(String slug);
}
