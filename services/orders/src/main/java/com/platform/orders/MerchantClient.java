package com.platform.orders;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@CircuitBreaker(name = "merchants")
class MerchantClient {
    private final ServiceHttp http;
    private final String token;

    MerchantClient(ServiceHttp http, @Value("${merchants}") String token) {
        this.http = http;
        this.token = token;
    }

    public ServiceHttp.Reply shop(String slug, UUID key) throws Exception {
        return http.call("merchants",token,"GET","stores/" + slug,key,null);
    }

    public ServiceHttp.Reply find(long merchant, UUID key) throws Exception {
        return http.call("merchants", token, "GET", "merchants/" + merchant, key, null);
    }
}
