package com.platform.name.Persistence.Entity.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextSyncJobStatus;
import com.platform.name.Domain.Integration.ErpNext.ErpNextSyncJobType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "erpnext_sync_jobs")
public class ErpNextSyncJobEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "connection_id")
    private Long connectionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_type", nullable = false, length = 60)
    private ErpNextSyncJobType jobType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private ErpNextSyncJobStatus status;

    @Column(name = "requested_by_subject", nullable = false, length = 255)
    private String requestedBySubject;

    @Builder.Default
    @Column(name = "processed_count", nullable = false)
    private int processedCount = 0;

    @Builder.Default
    @Column(name = "created_count", nullable = false)
    private int createdCount = 0;

    @Builder.Default
    @Column(name = "updated_count", nullable = false)
    private int updatedCount = 0;

    @Builder.Default
    @Column(name = "conflict_count", nullable = false)
    private int conflictCount = 0;

    @Builder.Default
    @Column(name = "failed_count", nullable = false)
    private int failedCount = 0;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
