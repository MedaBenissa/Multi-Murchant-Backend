package com.platform.shared;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** One bounded HTTP attempt. The caller owns reconciliation of writes with uncertain outcomes. */
@Component
public class PartnerHttp {
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final CircuitBreakerRegistry circuits;
    private final ObjectMapper json;

    public PartnerHttp(CircuitBreakerRegistry circuits, ObjectMapper json) {
        this.circuits = circuits;
        this.json = json;
    }

    public static String origin(String value) {
        var uri = URI.create(value);
        if (!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null
                || uri.getQuery()!=null || uri.getFragment()!=null || !uri.getPath().isEmpty())
            throw new IllegalArgumentException("Expected an HTTPS origin without a trailing slash");
        return value;
    }

    public JsonNode request(String circuit, String url, Map<String,String> headers, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4))
                .header("Accept","application/json");
        headers.forEach(request::header);
        if (body != null) request.POST(HttpRequest.BodyPublishers.ofString(body));
        return circuits.circuitBreaker(circuit).executeCallable(() -> {
            var response = client.send(request.build(),HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode()/100 != 2 || response.body().length > 2_000_000)
                throw new IOException("Unexpected partner response (" + response.statusCode() + ")");
            return json.readTree(response.body());
        });
    }
}
