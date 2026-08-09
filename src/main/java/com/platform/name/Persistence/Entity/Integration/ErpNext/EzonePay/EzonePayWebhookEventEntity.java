package com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayWebhookProcessingStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "ezone_pay_webhook_events", uniqueConstraints = @UniqueConstraint(
        name = "uk_ezone_webhook_event",
        columnNames = {"connection_id", "event_type", "transaction_id"}
))
public class EzonePayWebhookEventEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "event_type", nullable = false)
    private int eventType;

    @Column(name = "transaction_id", nullable = false)
    private Long transactionId;

    @Column(name = "order_reference", length = 160)
    private String orderReference;

    @Column(name = "payload_sha256", nullable = false, length = 64)
    private String payloadSha256;

    @Column(name = "raw_payload", columnDefinition = "TEXT")
    private String rawPayload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private EzonePayWebhookProcessingStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error_code", length = 100)
    private String lastErrorCode;

    @Column(name = "last_error_message", length = 500)
    private String lastErrorMessage;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        receivedAt = now;
        updatedAt = now;
        if (status == null) status = EzonePayWebhookProcessingStatus.Received;
        if (nextAttemptAt == null) nextAttemptAt = now;
        if (version == null) version = 0L;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
