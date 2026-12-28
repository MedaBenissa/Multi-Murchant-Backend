package com.platform.shared;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.github.resilience4j.spring6.circuitbreaker.configure.CircuitBreakerConfiguration;
import io.github.resilience4j.spring6.circuitbreaker.configure.CircuitBreakerConfigurationProperties;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@EnableAspectJAutoProxy(proxyTargetClass = true)
@Import(CircuitBreakerConfiguration.class)
public class Resilience {
    @Bean
    @ConfigurationProperties("resilience4j.circuitbreaker")
    CircuitBreakerConfigurationProperties breakerSettings() {
        return new CircuitBreakerConfigurationProperties();
    }

    @Bean
    MeterBinder circuitBreakerMetrics(CircuitBreakerRegistry registry) {
        return TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry);
    }

    public static int delay(int attempts) {
        return ThreadLocalRandom.current().nextInt(1, 2 << Math.clamp(attempts,0,6));
    }
}
