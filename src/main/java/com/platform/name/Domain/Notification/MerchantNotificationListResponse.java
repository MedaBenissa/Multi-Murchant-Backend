package com.platform.name.Domain.Notification;

import java.util.List;

public record MerchantNotificationListResponse(
        List<MerchantNotificationResponse> notifications,
        long unreadCount
) {
}
