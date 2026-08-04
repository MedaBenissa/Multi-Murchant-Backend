package com.platform.name.Persistence.Entity.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextProductSyncStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "erpnext_product_mappings")
public class ErpNextProductMappingEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "remote_item_code", nullable = false, length = 140)
    private String remoteItemCode;

    @Column(name = "last_remote_modified")
    private Instant lastRemoteModified;

    @Column(name = "last_synced_at", nullable = false)
    private Instant lastSyncedAt;

    @Column(name = "remote_snapshot_hash", nullable = false, length = 64)
    private String remoteSnapshotHash;

    @Column(name = "platform_snapshot_hash", nullable = false, length = 64)
    private String platformSnapshotHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "sync_status", nullable = false, length = 40)
    private ErpNextProductSyncStatus syncStatus;

    @Column(name = "conflict_reason", length = 500)
    private String conflictReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
        if (version == null) version = 0L;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
