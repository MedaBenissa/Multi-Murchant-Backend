package com.platform.name.Domain.Notification;

import java.math.BigDecimal;
import java.time.Instant;

public record MerchantNotificationResponse(
        Long id,
        MerchantNotificationType type,
        Long orderId,
        String customerName,
        BigDecimal amount,
        String orderStatus,
        String paymentStatus,
        String remoteStatus,
        Instant createdAt,
        boolean read
) {
}
