package com.platform.name.Controller;

import com.platform.name.Buisness.Payment.MerchantPaymentSettingsService;
import com.platform.name.Buisness.Store.Public.PublicStorefrontService;
import com.platform.name.Buisness.Security.PublicRequestRateLimiter;

import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilCheckoutOptionsResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilShippingQuoteRequest;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilShippingQuoteResponse;
import com.platform.name.Domain.Payment.PublicPaymentOptionsResponse;
import com.platform.name.Domain.Store.Public.PublicStorefrontResponse;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilCheckoutService;
import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.concurrent.TimeUnit;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/public/storefronts")
@RequiredArgsConstructor
public class PublicStorefrontController {

    private final PublicStorefrontService publicStorefrontService;
    private final DarbAssabilCheckoutService darbAssabilCheckoutService;
    private final MerchantPaymentSettingsService paymentSettingsService;
    private final PublicRequestRateLimiter publicRequestRateLimiter;

    @GetMapping("/{merchantSlug}")
    public ResponseEntity<PublicStorefrontResponse> getPublishedStorefront(@PathVariable String merchantSlug) {
        PublicStorefrontResponse response = publicStorefrontService.getPublishedStorefront(merchantSlug);

        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(30, TimeUnit.SECONDS).cachePublic()).body(response);
    }

    @GetMapping("/by-domain")
    public ResponseEntity<PublicStorefrontResponse> getPublishedStorefrontByDomain(@RequestParam String hostname) {
        PublicStorefrontResponse response = publicStorefrontService.getPublishedStorefrontByCustomDomain(hostname);

        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(30, TimeUnit.SECONDS).cachePublic()).body(response);
    }

    @GetMapping("/{merchantSlug}/payment-options")
    public ResponseEntity<PublicPaymentOptionsResponse> getPaymentOptions(
            @PathVariable String merchantSlug
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(paymentSettingsService.getPublicOptions(merchantSlug));
    }

    @GetMapping("/{merchantSlug}/shipping/destinations")
    public ResponseEntity<DarbAssabilCheckoutOptionsResponse> getShippingDestinations(
            @PathVariable String merchantSlug,
            HttpServletRequest request
    ) {
        publicRequestRateLimiter.check(request, "shipping-destinations", 60);
        DarbAssabilCheckoutOptionsResponse response = darbAssabilCheckoutService.getOptions(merchantSlug);

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @PostMapping("/{merchantSlug}/shipping/quote")
    public ResponseEntity<DarbAssabilShippingQuoteResponse> calculateShippingQuote(
            @PathVariable String merchantSlug,
            @RequestBody DarbAssabilShippingQuoteRequest request,
            HttpServletRequest servletRequest
    ) {
        publicRequestRateLimiter.check(servletRequest, "shipping-quote", 30);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(darbAssabilCheckoutService.quote(merchantSlug, request));
    }
}
