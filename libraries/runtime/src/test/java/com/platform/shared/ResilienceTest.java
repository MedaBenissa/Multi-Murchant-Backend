package com.platform.shared;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import static io.github.resilience4j.circuitbreaker.CircuitBreaker.State.*;
import static org.junit.jupiter.api.Assertions.*;

class ResilienceTest {
    @EnableConfigurationProperties
    static class Binding {}

    static class Dependency {
        @CircuitBreaker(name = "test")
        public void fail() throws IOException { throw new IOException("Timeout"); }
    }

    @Test void annotationUsesTheConfiguredCircuitAndOnlyOneRecoveryProbe() throws Exception {
        var metrics = new SimpleMeterRegistry();
        try (var context = new AnnotationConfigApplicationContext()) {
            String prefix = "resilience4j.circuitbreaker.instances.test.";
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                    prefix+"sliding-window-size", 3, prefix+"minimum-number-of-calls", 3,
                    prefix+"failure-rate-threshold", 100, prefix+"wait-duration-in-open-state", "500ms",
                    prefix+"permitted-number-of-calls-in-half-open-state", 1)));
            context.register(Binding.class, Resilience.class, Dependency.class);
            context.refresh();
            context.getBean(MeterBinder.class).bindTo(metrics);
            var registry = context.getBean(CircuitBreakerRegistry.class);
            var circuit = registry.circuitBreaker("test");
            var remote = context.getBean(Dependency.class);

            assertEquals(CLOSED, circuit.getState());
            for (int i=0; i<3; i++) assertThrows(IOException.class, remote::fail);
            assertEquals(OPEN, circuit.getState());
            assertThrows(CallNotPermittedException.class, remote::fail);
            assertEquals(CLOSED, registry.circuitBreaker("healthy").getState());
            assertNotNull(metrics.find("resilience4j.circuitbreaker.state").tag("name","test").gauge());
            Thread.sleep(550);
            assertTrue(circuit.tryAcquirePermission());
            assertEquals(HALF_OPEN, circuit.getState());
            assertFalse(circuit.tryAcquirePermission());
            circuit.onSuccess(1, java.util.concurrent.TimeUnit.MILLISECONDS);
            assertEquals(CLOSED, circuit.getState());
        } finally {
            metrics.close();
        }
    }
}
