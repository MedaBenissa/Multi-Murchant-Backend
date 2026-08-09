package com.platform.name.Controller;

import com.platform.name.Integration.ErpNext.EzonePay.EzonePayWebhookProcessor;
import com.platform.name.Integration.ErpNext.EzonePay.EzonePayWebhookService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/public/webhooks/ezone-pay")
public class EzonePayWebhookController {
    private final EzonePayWebhookService webhookService;
    private final EzonePayWebhookProcessor webhookProcessor;

    public EzonePayWebhookController(
            EzonePayWebhookService webhookService,
            EzonePayWebhookProcessor webhookProcessor
    ) {
        this.webhookService = webhookService;
        this.webhookProcessor = webhookProcessor;
    }

    @PostMapping(value = "/{callbackToken}", consumes = "application/json")
    public ResponseEntity<Map<String, Object>> receive(
            @PathVariable String callbackToken,
            @RequestHeader(name = "X-Signature", required = false) String signature,
            @RequestBody byte[] body
    ) {
        EzonePayWebhookService.ReceivedWebhook received = webhookService.receive(callbackToken, signature, body);
        if (!received.duplicate()) webhookProcessor.processAsync(received.eventId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("received", true, "duplicate", received.duplicate()));
    }
}
