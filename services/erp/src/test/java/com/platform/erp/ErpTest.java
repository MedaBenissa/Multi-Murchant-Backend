package com.platform.erp;

import com.platform.shared.OrderEvent;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ErpTest {
    @Test void acceptsSupportedEventsOnly() {
        assertEquals("CREDIT",Erp.document("refund.succeeded.v1"));
        assertThrows(IllegalArgumentException.class, () -> Erp.document("order.cancelled.v1"));
    }
}
