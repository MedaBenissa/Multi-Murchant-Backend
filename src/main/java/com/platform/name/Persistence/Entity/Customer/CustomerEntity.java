package com.platform.name.Persistence.Entity.Customer;


import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Entity
@Table(
        name = "customers",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_customers_merchant_email",
                        columnNames = {
                                "merchant_id",
                                "email"
                        }
                )
        },
        indexes = {
                @Index(
                        name = "idx_customers_merchant",
                        columnList = "merchant_id"
                ),
                @Index(
                        name = "idx_customers_merchant_created",
                        columnList = "merchant_id, created_at"
                )
        }
)
public class CustomerEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(length = 40)
    private String phone;

    @Column(length = 2000)
    private String notes;

    @Column(name = "order_count", nullable = false)
    @Builder.Default
    private long orderCount = 0L;
    @Column(name = "deleted_at")
    private Instant deletedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void applyDefaults() {
        if (orderCount < 0) {
            orderCount = 0;
        }
    }
}
