package com.platform.name.Persistence.Entity.Store.page;

import com.platform.name.Domain.Store.StorefrontPageType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StorefrontPageRepository extends JpaRepository<StorefrontPageEntity, Long> {
    Optional<StorefrontPageEntity> findByStorefrontIdAndPageType(Long storefrontId, StorefrontPageType pageType);

    List<StorefrontPageEntity> findAllByStorefrontId(Long storefrontId);

    List<StorefrontPageEntity> findAllByStorefrontIdOrderByIdAsc(
            Long storefrontId
    );
}
