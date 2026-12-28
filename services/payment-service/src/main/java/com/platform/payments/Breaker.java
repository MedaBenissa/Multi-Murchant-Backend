package com.platform.payments;

import java.time.Clock;

// A single recovery probe may pass after the cooldown. Declines are healthy HTTP responses.
final class Breaker {
    private final Clock clock;
    private int failures;
    private long reopenAt;
    private boolean probing;

    Breaker(Clock clock) { this.clock = clock; }

    synchronized boolean acquire() {
        if (failures < 3) return true;
        if (probing || clock.millis() < reopenAt) return false;
        probing = true;
        return true;
    }

    synchronized void complete(boolean healthy) {
        probing = false;
        failures = healthy ? 0 : failures + 1;
        if (failures >= 3) reopenAt = clock.millis() + 5000;
    }

    synchronized String state() {
        return failures < 3 ? "CLOSED" : probing ? "HALF_OPEN" : "OPEN";
    }
}
