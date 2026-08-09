package com.platform.name.Controller;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayPublicPaymentStatusResponse;
import com.platform.name.Integration.ErpNext.EzonePay.EzonePayPaymentService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/storefronts/{merchantSlug}/orders")
public class EzonePayPublicPaymentController {
    private final EzonePayPaymentService paymentService;

    public EzonePayPublicPaymentController(EzonePayPaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping("/{orderId}/payment-status")
    public ResponseEntity<EzonePayPublicPaymentStatusResponse> status(
            @PathVariable String merchantSlug,
            @PathVariable Long orderId,
            @RequestHeader("X-Payment-Status-Token") String token
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(paymentService.publicStatus(merchantSlug, orderId, token));
    }
}
