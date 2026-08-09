package com.platform.name.Persistence.Entity.Subscription;

import com.platform.name.Domain.Subscription.SubscriptionPlanCode;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
@Entity
@Table(name = "subscription_plans")
public class SubscriptionPlanEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING) @Column(name = "code", nullable = false, unique = true, length = 40)
    private SubscriptionPlanCode code;
    @Column(name = "name", nullable = false, length = 100)
    private String name;
    @Column(name = "duration_months", nullable = false)
    private int durationMonths;
    @Column(name = "price", nullable = false, precision = 19, scale = 2)
    private BigDecimal price;
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;
    @Column(name = "active", nullable = false)
    @Builder.Default private boolean active = true;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version @Column(name = "version", nullable = false)
    private Long version;
    @PrePersist void create() { Instant now = Instant.now(); createdAt = now; updatedAt = now; if (version == null) version = 0L; }
    @PreUpdate void update() { updatedAt = Instant.now(); }
}
