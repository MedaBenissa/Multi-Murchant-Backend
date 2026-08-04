package com.platform.name.Persistence.Entity.Notification;

import com.platform.name.Domain.Notification.MerchantNotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "merchant_notifications",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_merchant_notification_dedupe",
                columnNames = {"merchant_id", "dedupe_key"}
        )
)
public class MerchantNotificationEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 80)
    private MerchantNotificationType type;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "customer_name", length = 255)
    private String customerName;

    @Column(name = "amount", precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "order_status", length = 40)
    private String orderStatus;

    @Column(name = "payment_status", length = 40)
    private String paymentStatus;

    @Column(name = "remote_status", length = 100)
    private String remoteStatus;

    @Column(name = "dedupe_key", nullable = false, length = 255)
    private String dedupeKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
