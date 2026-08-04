package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.ErpNextSyncJobStatus;
import com.platform.name.Domain.Integration.ErpNext.ErpNextSyncJobType;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextSyncJobEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextSyncJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class ErpNextSyncJobStore {
    private final ErpNextSyncJobRepository repository;

    public ErpNextSyncJobStore(ErpNextSyncJobRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ErpNextSyncJobEntity start(
            Long merchantId,
            ErpNextConnectionEntity connection,
            String requestedBySubject,
            ErpNextSyncJobType type
    ) {
        Instant now = Instant.now();
        return repository.save(ErpNextSyncJobEntity.builder()
                .merchantId(merchantId)
                .connectionId(connection.getId())
                .requestedBySubject(requestedBySubject)
                .jobType(type)
                .status(ErpNextSyncJobStatus.Running)
                .startedAt(now)
                .build());
    }

    @Transactional
    public void complete(ErpNextSyncJobEntity job, int processedCount) {
        job.setProcessedCount(processedCount);
        job.setStatus(ErpNextSyncJobStatus.Completed);
        job.setCompletedAt(Instant.now());
        repository.save(job);
    }

    @Transactional
    public void complete(
            ErpNextSyncJobEntity job,
            int processedCount,
            int createdCount,
            int updatedCount,
            int conflictCount
    ) {
        job.setProcessedCount(processedCount);
        job.setCreatedCount(createdCount);
        job.setUpdatedCount(updatedCount);
        job.setConflictCount(conflictCount);
        job.setStatus(ErpNextSyncJobStatus.Completed);
        job.setCompletedAt(Instant.now());
        repository.save(job);
    }

    @Transactional
    public void fail(ErpNextSyncJobEntity job, RuntimeException exception) {
        job.setStatus(ErpNextSyncJobStatus.Failed);
        job.setFailedCount(1);
        job.setCompletedAt(Instant.now());
        if (exception instanceof ErpNextIntegrationException integrationException) {
            job.setErrorCode(limit(integrationException.getErrorCode(), 100));
            job.setErrorMessage(limit(integrationException.getReason(), 500));
        } else {
            job.setErrorCode("UNEXPECTED_SYNC_FAILURE");
            job.setErrorMessage("ERPNext synchronization failed unexpectedly");
        }
        repository.save(job);
    }

    private String limit(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
