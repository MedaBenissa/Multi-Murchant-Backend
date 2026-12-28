package com.platform.orders;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SagaTest {
    @Test void onlyDefinitiveDeclinesReleaseInventory() {
        for (String state:new String[]{"QUEUED","UNKNOWN","TIMEOUT"})
            assertEquals("PAYMENT_PENDING",Saga.outcome(state,false,"PAYMENT_PENDING"));
        assertEquals("REVIEW",Saga.outcome("REVIEW",false,"PAYMENT_PENDING"));
        assertEquals("RELEASING",Saga.outcome("DECLINED",false,"PAYMENT_PENDING"));
        assertEquals("REFUND_DECLINED",Saga.outcome("DECLINED",true,"PAYMENT_PENDING"));
        assertEquals("PAID",Saga.outcome("SUCCEEDED",false,"REVIEW"));
    }
    @Test void canonicalKeyAndSeparateRequestScopes() {
        UUID key=UUID.randomUUID();
        assertEquals(key,CheckoutApi.uuid(key.toString()));
        assertThrows(RuntimeException.class, () -> CheckoutApi.uuid("1-2-3-4-5"));
        assertNotEquals(CheckoutApi.hash("order/1"),CheckoutApi.hash("refund/1"));
    }
}
