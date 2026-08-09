package com.platform.name.Persistence.Entity.Subscription;

import com.platform.name.Domain.Subscription.MerchantSubscriptionStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
@Entity
@Table(name = "merchant_subscriptions")
public class MerchantSubscriptionEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "merchant_id", nullable = false, unique = true)
    private Long merchantId;
    @Enumerated(EnumType.STRING) @Column(name = "status", nullable = false, length = 30)
    private MerchantSubscriptionStatus status;
    @Column(name = "trial_started_at", nullable = false, updatable = false)
    private Instant trialStartedAt;
    @Column(name = "trial_ends_at", nullable = false)
    private Instant trialEndsAt;
    @Column(name = "current_period_ends_at")
    private Instant currentPeriodEndsAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version @Column(name = "version", nullable = false)
    private Long version;
    @PrePersist void create() { Instant now = Instant.now(); createdAt = now; updatedAt = now; if (version == null) version = 0L; }
    @PreUpdate void update() { updatedAt = Instant.now(); }
}
