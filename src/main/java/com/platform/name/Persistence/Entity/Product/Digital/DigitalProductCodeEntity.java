package com.platform.name.Persistence.Entity.Product.Digital;

import com.platform.name.Domain.Product.DigitalCodeStatus;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(
        name = "digital_product_codes",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_digital_product_code_hash", columnNames = {"merchant_id", "code_hash"})
        },
        indexes = {
                @Index(name = "idx_digital_code_product_status", columnList = "product_id,status,id"),
                @Index(name = "idx_digital_code_reserved_order", columnList = "reserved_order_id"),
                @Index(name = "idx_digital_code_delivered_order", columnList = "delivered_order_id")
        }
)
public class DigitalProductCodeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private ProductEntity product;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "encrypted_code", nullable = false, columnDefinition = "TEXT")
    private String encryptedCode;

    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;

    @Column(name = "code_hint", nullable = false, length = 32)
    private String codeHint;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    @Builder.Default
    private DigitalCodeStatus status = DigitalCodeStatus.Available;

    @Column(name = "reserved_order_id")
    private Long reservedOrderId;

    @Column(name = "reserved_at")
    private Instant reservedAt;

    @Column(name = "delivered_order_id")
    private Long deliveredOrderId;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @PrePersist
    void beforeInsert() {
        Instant now = Instant.now();
        if (status == null) status = DigitalCodeStatus.Available;
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void beforeUpdate() {
        updatedAt = Instant.now();
    }
}
