package com.platform.name.Controller;

import com.platform.name.Buisness.Store.Public.PublicStorefrontService;

import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilCheckoutOptionsResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilShippingQuoteRequest;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilShippingQuoteResponse;
import com.platform.name.Domain.Store.Public.PublicStorefrontResponse;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilCheckoutService;
import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/public/storefronts")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class PublicStorefrontController {

    private final PublicStorefrontService publicStorefrontService;
    private final DarbAssabilCheckoutService darbAssabilCheckoutService;

    @GetMapping("/{merchantSlug}")
    public ResponseEntity<PublicStorefrontResponse> getPublishedStorefront(@PathVariable String merchantSlug) {
        PublicStorefrontResponse response = publicStorefrontService.getPublishedStorefront(merchantSlug);

        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(30, TimeUnit.SECONDS).cachePublic()).body(response);
    }

    @GetMapping("/{merchantSlug}/shipping/destinations")
    public ResponseEntity<DarbAssabilCheckoutOptionsResponse> getShippingDestinations(@PathVariable String merchantSlug) {
        DarbAssabilCheckoutOptionsResponse response = darbAssabilCheckoutService.getOptions(merchantSlug);

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @PostMapping("/{merchantSlug}/shipping/quote")
    public ResponseEntity<DarbAssabilShippingQuoteResponse> calculateShippingQuote(@PathVariable String merchantSlug, @RequestBody DarbAssabilShippingQuoteRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(darbAssabilCheckoutService.quote(merchantSlug, request));
    }
}
