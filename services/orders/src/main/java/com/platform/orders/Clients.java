package com.platform.orders;

import com.platform.shared.Resilience;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
class Clients {
    record Reply(int code, JsonNode body) {}
    private final Map<String,CircuitBreaker> breakers=new TreeMap<>();
    private final Map<String,String> tokens;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
    private final ObjectMapper json;

    Clients(ObjectMapper json,@Value("${merchants}") String merchants,@Value("${catalog}") String catalog,
            @Value("${payments}") String payments) {
        this.json=json;
        tokens=Map.of("merchants",merchants,"catalog",catalog,"payments",payments);
        tokens.keySet().forEach(s -> breakers.put(s,Resilience.breaker(s)));
    }

    Map<String,String> states() {
        Map<String,String> result=new TreeMap<>();
        breakers.forEach((s,b) -> result.put(s,b.getState().name()));
        return result;
    }

    Reply call(String service,String method,String path,UUID key,Object data) throws Exception {
        return breakers.get(service).executeCallable(() -> {
            var body=data==null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data));
            var request=HttpRequest.newBuilder(URI.create("http://"+service+":8080/internal/v1/"+path))
                    .header("Authorization","Bearer "+tokens.get(service))
                    .header("X-Correlation-Id",key.toString()).header("Idempotency-Key",key.toString())
                    .header("Content-Type","application/json")
                    .method(method,body).timeout(Duration.ofSeconds(service.equals("payments")? 3:2)).build();
            var response=http.send(request,HttpResponse.BodyHandlers.ofString());
            int code=response.statusCode();
            if (code!=200 && code!=202 && code!=404 && code!=409)
                throw new java.io.IOException("Unexpected upstream status "+code);
            return new Reply(code,code>=400 ? null : json.readTree(response.body()));
        });
    }
}
