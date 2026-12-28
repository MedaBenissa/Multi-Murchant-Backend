package com.platform.shared;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

public final class Resilience {
    private Resilience() {}

    public static CircuitBreaker breaker(String dependency) {
        return CircuitBreaker.of(dependency, CircuitBreakerConfig.custom()
                .slidingWindowSize(3).minimumNumberOfCalls(3).failureRateThreshold(100)
                .waitDurationInOpenState(Duration.ofSeconds(5))
                .permittedNumberOfCallsInHalfOpenState(1).build());
    }

    public static int delay(int attempts) {
        return ThreadLocalRandom.current().nextInt(1, 2 << Math.clamp(attempts,0,6));
    }
}
