package com.platform.payments;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;


class OperationTest {
    private final UUID key = UUID.randomUUID();

    private Operation capture(String amount) {
        return new Operation(1,key,"CAPTURE","ORDER",1,key,new BigDecimal(amount),"EUR",UUID.randomUUID());
    }

    @Test void sameMoneyAndDifferentTraceHaveSameHash() {
        assertEquals(capture("9.0").fingerprint(), capture("9.00").fingerprint());
        assertNotEquals(capture("9").fingerprint(), capture("10").fingerprint());
    }

    @Test void rejectInvalidMoneyAndReusedRefundKey() {
        for (String value : new String[]{"0","-1","1.001","100000000000000000"}) {
            assertThrows(IllegalArgumentException.class, () -> capture(value));
        }
        assertThrows(IllegalArgumentException.class, () -> new Operation(1,key,"REFUND","ORDER",
                1,key,BigDecimal.ONE,"EUR",UUID.randomUUID()));
    }

    @Test void halfOpenPermitsExactlyOneProbe() {
        class TestClock extends Clock {
            Instant now = Instant.EPOCH;
            public Instant instant() { return now; }
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
        }
        TestClock clock = new TestClock();
        Breaker breaker = new Breaker(clock);
        for (int i=0; i<3; i++) {
            assertTrue(breaker.acquire());
            breaker.complete(false);
        }
        assertFalse(breaker.acquire());
        clock.now = Instant.ofEpochMilli(5001L);
        assertTrue(breaker.acquire());
        assertEquals("HALF_OPEN",breaker.state());
        assertFalse(breaker.acquire());
        breaker.complete(true);
        assertEquals("CLOSED",breaker.state());
    }
}
