package com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil;

import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentCreationStatus;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "darb_assabil_shipments",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_darb_assabil_shipment_order",
                columnNames = "order_id"
        )
)
public class DarbAssabilShipmentEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private OrderEntity order;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private DarbAssabilShipmentCreationStatus status;

    @Column(name = "remote_contact_id", length = 255)
    private String remoteContactId;

    @Column(name = "remote_shipment_id", length = 255)
    private String remoteShipmentId;

    @Column(name = "remote_reference", length = 255)
    private String remoteReference;

    @Column(name = "remote_status", length = 80)
    private String remoteStatus;

    @Column(name = "attempt_count", nullable = false)
    @Builder.Default
    private Integer attemptCount = 0;

    @Column(name = "last_error_code", length = 120)
    private String lastErrorCode;

    @Column(name = "last_error_message", length = 500)
    private String lastErrorMessage;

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
        if (status == null) status = DarbAssabilShipmentCreationStatus.Creating;
        if (attemptCount == null) attemptCount = 0;
        if (version == null) version = 0L;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
