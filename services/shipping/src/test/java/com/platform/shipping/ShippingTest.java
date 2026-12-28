package com.platform.shipping;

import com.platform.shared.OrderEvent;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShippingTest {
    @Test void acceptsSupportedEventsOnly() {
        assertEquals("DEMO-1-2",Shipping.tracking(new OrderEvent("order.confirmed.v1",null,1,2,null,"EUR")));
        assertThrows(IllegalArgumentException.class, () -> Shipping.tracking(new OrderEvent("refund.succeeded.v1",null,1,2,null,"EUR")));
    }
}
