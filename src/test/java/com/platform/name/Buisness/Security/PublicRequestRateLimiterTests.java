package com.platform.name.Buisness.Security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;

class PublicRequestRateLimiterTests {
    @Test
    void aForwardedAddressCannotResetThePeerLimit() {
        var limiter = new PublicRequestRateLimiter();
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.1");
        limiter.check(request, "checkout", 2);
        limiter.check(request, "checkout", 2);
        request.addHeader("X-Forwarded-For", "192.0.2.2");

        assertThrows(PublicRateLimitException.class, () -> limiter.check(request, "checkout", 2));
        assertDoesNotThrow(() -> limiter.check(request, "catalog", 2));
        request.setRemoteAddr("192.0.2.2");
        assertDoesNotThrow(() -> limiter.check(request, "checkout", 2));
    }
}
