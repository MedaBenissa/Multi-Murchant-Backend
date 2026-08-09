package com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayWebhookProcessingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EzonePayWebhookEventRepository extends JpaRepository<EzonePayWebhookEventEntity, Long> {
    Optional<EzonePayWebhookEventEntity> findByConnectionIdAndEventTypeAndTransactionId(
            Long connectionId,
            int eventType,
            Long transactionId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM EzonePayWebhookEventEntity e WHERE e.id = :id")
    Optional<EzonePayWebhookEventEntity> findByIdForUpdate(@Param("id") Long id);

    List<EzonePayWebhookEventEntity> findByStatusInAndNextAttemptAtBeforeOrderByReceivedAtAsc(
            Collection<EzonePayWebhookProcessingStatus> statuses,
            Instant nextAttemptAt,
            Pageable pageable
    );
}
