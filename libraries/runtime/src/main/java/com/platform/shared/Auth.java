package com.platform.shared;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class Auth extends OncePerRequestFilter {
    private final String internal, demo;

    Auth(@Value("${inbound}") String internal, @Value("${operator}") String demo) {
        if (internal.length() < 32 || demo.length() < 32) throw new IllegalStateException("Missing credentials");
        this.internal = internal;
        this.demo = demo;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {
        String uri = request.getServletPath();
        String key = request.getHeader("X-Correlation-Id");
        if (key == null) key = request.getHeader("Idempotency-Key");
        if (key == null || !key.matches("[a-zA-Z0-9-]{1,64}")) key = UUID.randomUUID().toString();
        response.setHeader("X-Correlation-Id", key);
        try (var ignored = MDC.putCloseable("correlationId",key)) {
            boolean storefront = uri.matches("/api/public/storefronts/[a-z0-9-]{2,64}(/orders(/[0-9a-f-]{36})?)?");
            if (!uri.equals("/actuator/health") && !storefront) {
                String token = uri.startsWith("/api/v1/") ? demo : internal;
                String auth = request.getHeader("Authorization");
                if (auth == null || !MessageDigest.isEqual(("Bearer " + token).getBytes(StandardCharsets.UTF_8),
                        auth.getBytes(StandardCharsets.UTF_8))) {
                    response.sendError(401);
                    return;
                }
            }
            chain.doFilter(request,response);
        }
    }
}
