package com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayPaymentStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "ezone_pay_payments")
public class EzonePayPaymentEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    @Column(name = "payment_link_id", unique = true, length = 100)
    private String paymentLinkId;

    @Column(name = "payment_link_url", length = 2048)
    private String paymentLinkUrl;

    @Column(name = "order_reference", nullable = false, unique = true, length = 160)
    private String orderReference;

    @Column(name = "internal_reference", nullable = false, length = 160)
    private String internalReference;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    private EzonePayPaymentStatus status;

    @Column(name = "public_status_token_hash", nullable = false, unique = true, length = 64)
    private String publicStatusTokenHash;

    @Column(name = "remote_transaction_id", unique = true)
    private Long remoteTransactionId;

    @Column(name = "remote_payment_method", length = 120)
    private String remotePaymentMethod;

    @Column(name = "commission", precision = 19, scale = 2)
    private BigDecimal commission;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_error_code", length = 100)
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
        if (status == null) status = EzonePayPaymentStatus.Creating;
        if (version == null) version = 0L;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
