package com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DarbAssabilConnectionRepository extends JpaRepository<DarbAssabilConnectionEntity, Long> {
    Optional<DarbAssabilConnectionEntity> findByMerchantId(Long merchantId);

    void deleteByMerchantId(Long merchantId);
}
