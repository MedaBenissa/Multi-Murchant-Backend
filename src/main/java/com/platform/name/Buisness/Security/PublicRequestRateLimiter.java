package com.platform.name.Buisness.Security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Small, in-process abuse guard for public storefront endpoints. It deliberately
 * uses the socket peer rather than blindly trusting forwarded headers. Deployments
 * with multiple API instances should additionally enforce the same limits at the
 * reverse proxy/API gateway.
 */
@Component
public class PublicRequestRateLimiter {
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int MAX_TRACKED_WINDOWS = 20_000;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong requests = new AtomicLong();

    public void check(HttpServletRequest request, String route, int maximumPerMinute) {
        Instant now = Instant.now();
        String key = route + ':' + request.getRemoteAddr();
        if (!windows.containsKey(key) && windows.size() >= MAX_TRACKED_WINDOWS) {
            windows.entrySet().removeIf(entry -> !entry.getValue().startedAt.plus(WINDOW).isAfter(now));
            if (windows.size() >= MAX_TRACKED_WINDOWS) {
                throw new PublicRateLimitException();
            }
        }
        Window window = windows.compute(key, (ignored, previous) -> {
            if (previous == null || !previous.startedAt.plus(WINDOW).isAfter(now)) {
                return new Window(now, 1);
            }
            return new Window(previous.startedAt, previous.count + 1);
        });
        if (requests.incrementAndGet() % 512 == 0) {
            windows.entrySet().removeIf(entry -> !entry.getValue().startedAt.plus(WINDOW.multipliedBy(2)).isAfter(now));
        }
        if (window.count > maximumPerMinute) {
            throw new PublicRateLimitException();
        }
    }

    private record Window(Instant startedAt, int count) {
    }
}
