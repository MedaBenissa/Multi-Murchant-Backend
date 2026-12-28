package com.platform.orders;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
class ServiceHttp {
    record Reply(int code, JsonNode body) {}
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
    private final ObjectMapper json;

    ServiceHttp(ObjectMapper json) { this.json = json; }

    Reply call(String service, String token, String method, String path, UUID key, Object data)
            throws IOException, InterruptedException {
        var body = data == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data));
        var request = HttpRequest.newBuilder(URI.create("http://" + service + ":8080/internal/v1/" + path))
                .header("Authorization", "Bearer " + token)
                .header("X-Correlation-Id", key.toString())
                .header("Idempotency-Key", key.toString())
                .header("Content-Type", "application/json")
                .method(method, body).timeout(Duration.ofSeconds(service.equals("payments") ? 3 : 2)).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        int code = response.statusCode();
        // Expected domain responses, including an absent operation, are healthy network calls.
        if (code != 200 && code != 202 && code != 404 && code != 409)
            throw new IOException("Unexpected upstream status " + code);
        return new Reply(code, code >= 400 ? null : json.readTree(response.body()));
    }
}
