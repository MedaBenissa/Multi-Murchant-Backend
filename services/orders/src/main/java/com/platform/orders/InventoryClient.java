package com.platform.orders;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@CircuitBreaker(name = "catalog")
class InventoryClient {
    private final ServiceHttp http;
    private final String token;

    InventoryClient(ServiceHttp http, @Value("${catalog}") String token) {
        this.http = http;
        this.token = token;
    }

    public ServiceHttp.Reply products(long merchant, UUID key) throws Exception {
        return http.call("catalog",token,"GET","merchants/" + merchant + "/products",key,null);
    }

    public ServiceHttp.Reply reserve(UUID key, Object basket) throws Exception {
        return http.call("catalog", token, "PUT", "reservations/" + key, key, basket);
    }

    public ServiceHttp.Reply transition(UUID key, String action) throws Exception {
        return http.call("catalog", token, "PUT", "reservations/" + key + "/" + action, key, null);
    }
}
