package com.platform.name.Controller;

import com.platform.name.Buisness.Payment.MerchantPaymentSettingsService;
import com.platform.name.Domain.Payment.MerchantPaymentSettingsResponse;
import com.platform.name.Domain.Payment.UpdateMerchantPaymentSettingsRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/payment-settings")
@RequiredArgsConstructor
public class MerchantPaymentSettingsController {
    private final MerchantPaymentSettingsService paymentSettingsService;

    @GetMapping
    public ResponseEntity<MerchantPaymentSettingsResponse> getSettings(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(paymentSettingsService.getSettings(merchantId, jwt.getSubject()));
    }

    @PutMapping
    public ResponseEntity<MerchantPaymentSettingsResponse> updateSettings(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestBody UpdateMerchantPaymentSettingsRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(paymentSettingsService.updateSettings(merchantId, jwt.getSubject(), request));
    }
}
