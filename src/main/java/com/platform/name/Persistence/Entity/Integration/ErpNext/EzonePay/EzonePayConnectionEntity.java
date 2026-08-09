package com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayConnectionStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "ezone_pay_connections")
public class EzonePayConnectionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false, unique = true)
    private Long merchantId;

    @Column(name = "base_url", nullable = false, length = 2048)
    private String baseUrl;

    @Column(name = "encrypted_api_key", nullable = false, columnDefinition = "TEXT")
    private String encryptedApiKey;

    @Column(name = "api_key_prefix", nullable = false, length = 40)
    private String apiKeyPrefix;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    private EzonePayConnectionStatus status;

    @Column(name = "payment_methods_json", nullable = false, columnDefinition = "TEXT")
    private String paymentMethodsJson;

    @Column(name = "excluded_payment_method_ids_json", nullable = false, columnDefinition = "TEXT")
    private String excludedPaymentMethodIdsJson;

    @Column(name = "webhook_subscription_id", length = 100)
    private String webhookSubscriptionId;

    @Column(name = "webhook_callback_url", length = 2048)
    private String webhookCallbackUrl;

    @Column(name = "encrypted_webhook_secret", columnDefinition = "TEXT")
    private String encryptedWebhookSecret;

    @Column(name = "webhook_callback_token", nullable = false, unique = true, length = 80)
    private String webhookCallbackToken;

    @Column(name = "webhook_active", nullable = false)
    private boolean webhookActive;

    @Column(name = "last_verified_at")
    private Instant lastVerifiedAt;

    @Column(name = "last_reconciled_at")
    private Instant lastReconciledAt;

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
        if (status == null) status = EzonePayConnectionStatus.Disabled;
        if (paymentMethodsJson == null) paymentMethodsJson = "[]";
        if (excludedPaymentMethodIdsJson == null) excludedPaymentMethodIdsJson = "[]";
        if (version == null) version = 0L;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
