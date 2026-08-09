package com.platform.name.Persistence.Entity.Subscription;

import com.platform.name.Domain.Subscription.SubscriptionPlanCode;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A short-lived checkout link.  It deliberately is not a subscription payment:
 * a payment is only recorded after Ezone confirms that money was received.
 */
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
@Entity
@Table(name = "subscription_ezone_payment_intents")
public class SubscriptionEzonePaymentIntentEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;
    @Column(name = "subscription_id", nullable = false)
    private Long subscriptionId;
    @Enumerated(EnumType.STRING) @Column(name = "plan_code", nullable = false, length = 40)
    private SubscriptionPlanCode planCode;
    @Column(name = "plan_name", nullable = false, length = 100)
    private String planName;
    @Column(name = "duration_months", nullable = false)
    private int durationMonths;
    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;
    @Column(name = "reference", nullable = false, unique = true, length = 80)
    private String reference;
    @Column(name = "payment_link_id", unique = true, length = 100)
    private String paymentLinkId;
    @Column(name = "payment_link_url", length = 2048)
    private String paymentLinkUrl;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version @Column(name = "version", nullable = false)
    private Long version;

    @PrePersist void create() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
        if (version == null) version = 0L;
    }
    @PreUpdate void update() { updatedAt = Instant.now(); }
}
