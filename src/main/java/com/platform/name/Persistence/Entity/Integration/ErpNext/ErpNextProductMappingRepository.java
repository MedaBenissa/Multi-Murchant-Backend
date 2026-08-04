package com.platform.name.Persistence.Entity.Integration.ErpNext;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ErpNextProductMappingRepository extends JpaRepository<ErpNextProductMappingEntity, Long> {
    Optional<ErpNextProductMappingEntity> findByConnectionIdAndRemoteItemCode(Long connectionId, String remoteItemCode);

    List<ErpNextProductMappingEntity> findAllByMerchantIdAndProductIdIn(Long merchantId, Collection<Long> productIds);
}
