package com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DarbAssabilSettingsRepository extends JpaRepository<DarbAssabilSettingsEntity, Long> {
    Optional<DarbAssabilSettingsEntity> findByMerchantId(Long merchantId);
}
