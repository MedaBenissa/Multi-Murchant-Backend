package com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil;

import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentCreationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DarbAssabilShipmentRepository extends JpaRepository<DarbAssabilShipmentEntity, Long> {
    Optional<DarbAssabilShipmentEntity> findByOrder_Id(Long orderId);

    List<DarbAssabilShipmentEntity> findTop20ByStatusAndAttemptCountLessThanOrderByUpdatedAtAsc(
            DarbAssabilShipmentCreationStatus status,
            Integer maximumAttempts
    );

    long countByMerchantIdAndStatus(
            Long merchantId,
            DarbAssabilShipmentCreationStatus status
    );

    @Query(
            value = """
                SELECT
                    CASE
                        WHEN shipment.status = 'Failed' THEN 'failed'
                        WHEN shipment.status = 'Creating' THEN 'creating'
                        ELSE COALESCE(NULLIF(LOWER(shipment.remote_status), ''), 'created')
                    END AS "status",
                    COUNT(*) AS "count"
                FROM darb_assabil_shipments shipment
                WHERE shipment.merchant_id = :merchantId
                GROUP BY 1
                ORDER BY 1
                """,
            nativeQuery = true
    )
    List<DarbStatusCountProjection> getDashboardStatusCounts(
            @Param("merchantId") Long merchantId
    );
}
