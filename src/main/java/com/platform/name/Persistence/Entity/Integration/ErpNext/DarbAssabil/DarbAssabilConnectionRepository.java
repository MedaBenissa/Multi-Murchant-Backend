package com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface DarbAssabilConnectionRepository extends JpaRepository<DarbAssabilConnectionEntity, Long> {
    Optional<DarbAssabilConnectionEntity> findByMerchantId(Long merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select connection from DarbAssabilConnectionEntity connection where connection.merchantId = :merchantId")
    Optional<DarbAssabilConnectionEntity> findByMerchantIdForUpdate(
            @Param("merchantId") Long merchantId
    );

    void deleteByMerchantId(Long merchantId);
}
