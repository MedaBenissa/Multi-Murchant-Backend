package com.platform.orders;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@CircuitBreaker(name = "payments")
class PaymentClient {
    private final ServiceHttp http;
    private final String token;

    PaymentClient(ServiceHttp http, @Value("${payments}") String token) {
        this.http = http;
        this.token = token;
    }

    public ServiceHttp.Reply lookup(long merchant, UUID key) throws Exception {
        return http.call("payments", token, "GET", "operations/" + merchant + "/" + key, key, null);
    }

    public ServiceHttp.Reply submit(UUID key, Object command) throws Exception {
        return http.call("payments", token, "POST", "operations", key, command);
    }
}
