package com.platform.name.Controller;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.ConnectEzonePayRequest;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayConnectionResponse;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayReconciliationResponse;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.UpdateEzonePaySettingsRequest;
import com.platform.name.Integration.ErpNext.EzonePay.EzonePayConnectionService;
import com.platform.name.Integration.ErpNext.EzonePay.EzonePayPaymentService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/integrations/ezone-pay")
public class EzonePayIntegrationController {
    private final EzonePayConnectionService connectionService;
    private final EzonePayPaymentService paymentService;

    public EzonePayIntegrationController(
            EzonePayConnectionService connectionService,
            EzonePayPaymentService paymentService
    ) {
        this.connectionService = connectionService;
        this.paymentService = paymentService;
    }

    @GetMapping
    public ResponseEntity<EzonePayConnectionResponse> get(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return noStore(connectionService.get(merchantId, jwt.getSubject()));
    }

    @PostMapping("/connect")
    public ResponseEntity<EzonePayConnectionResponse> connect(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestBody ConnectEzonePayRequest request
    ) {
        return noStore(connectionService.connect(merchantId, jwt.getSubject(), request));
    }

    @PostMapping("/verify")
    public ResponseEntity<EzonePayConnectionResponse> verify(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return noStore(connectionService.verify(merchantId, jwt.getSubject()));
    }

    @PutMapping("/settings")
    public ResponseEntity<EzonePayConnectionResponse> updateSettings(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestBody UpdateEzonePaySettingsRequest request
    ) {
        return noStore(connectionService.updateSettings(merchantId, jwt.getSubject(), request));
    }

    @PostMapping("/webhook/test")
    public ResponseEntity<EzonePayConnectionResponse> testWebhook(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return noStore(connectionService.testWebhook(merchantId, jwt.getSubject()));
    }

    @PostMapping("/reconcile")
    public ResponseEntity<EzonePayReconciliationResponse> reconcile(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        connectionService.get(merchantId, jwt.getSubject());
        return ResponseEntity.ok(paymentService.reconcileMerchant(merchantId));
    }

    @DeleteMapping
    public ResponseEntity<Void> disconnect(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        connectionService.disconnect(merchantId, jwt.getSubject());
        return ResponseEntity.noContent().build();
    }

    private <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
