package com.platform.name.Persistence.Entity.Integration.ErpNext;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ErpNextConnectionRepository extends JpaRepository<ErpNextConnectionEntity, Long> {
    Optional<ErpNextConnectionEntity> findByMerchantId(Long merchantId);

    void deleteByMerchantId(Long merchantId);
}
