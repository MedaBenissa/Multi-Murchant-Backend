package com.platform.notifications;

import com.platform.shared.OrderEvent;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NotificationsTest {
    @Test void acceptsSupportedEventsOnly() {
        assertEquals("Order confirmed",Notifications.subject("order.confirmed.v1"));
        assertThrows(IllegalArgumentException.class, () -> Notifications.subject("order.confirmed.v2"));
    }
}
