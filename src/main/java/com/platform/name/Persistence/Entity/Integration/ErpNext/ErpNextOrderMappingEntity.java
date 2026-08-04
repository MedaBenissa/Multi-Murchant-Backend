package com.platform.name.Persistence.Entity.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncAction;
import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "erpnext_order_mappings")
public class ErpNextOrderMappingEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "remote_sales_order_name", length = 255)
    private String remoteSalesOrderName;

    @Column(name = "remote_delivery_note_name", length = 255)
    private String remoteDeliveryNoteName;

    @Column(name = "remote_sales_invoice_name", length = 255)
    private String remoteSalesInvoiceName;

    @Column(name = "remote_payment_entry_name", length = 255)
    private String remotePaymentEntryName;

    @Enumerated(EnumType.STRING)
    @Column(name = "desired_action", nullable = false, length = 40)
    private ErpNextOrderSyncAction desiredAction;

    @Enumerated(EnumType.STRING)
    @Column(name = "sync_status", nullable = false, length = 40)
    private ErpNextOrderSyncStatus syncStatus;

    @Builder.Default
    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 0;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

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
        if (nextAttemptAt == null) nextAttemptAt = now;
        if (version == null) version = 0L;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
