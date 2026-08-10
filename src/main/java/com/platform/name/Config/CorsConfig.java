package com.platform.name.Config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
public class CorsConfig {
    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${platform.cors.allowed-origins:http://localhost:5173}") String configuredOrigins
    ) {
        List<String> applicationOrigins = Arrays.stream(configuredOrigins.split(","))
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
        if (applicationOrigins.isEmpty()) {
            throw new IllegalStateException("At least one frontend CORS origin must be configured");
        }

        CorsConfiguration publicApi = baseConfiguration();
        publicApi.setAllowedOriginPatterns(List.of("*"));

        CorsConfiguration applicationApi = baseConfiguration();
        applicationApi.setAllowedOrigins(applicationOrigins);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/public/**", publicApi);
        source.registerCorsConfiguration("/api/v1/public/**", publicApi);
        source.registerCorsConfiguration("/api/**", applicationApi);
        return source;
    }

    private CorsConfiguration baseConfiguration() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(
                "Authorization",
                "Content-Type",
                "Accept",
                "Idempotency-Key",
                "X-Requested-With",
                "X-Order-Access-Token",
                "X-Digital-Delivery-Token",
                "X-Payment-Status-Token"
        ));
        configuration.setExposedHeaders(List.of("Location"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);
        return configuration;
    }
}
