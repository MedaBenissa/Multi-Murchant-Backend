package com.platform.name.Controller;


import com.platform.name.Buisness.MerchantService.MerchantService;
import com.platform.name.Domain.Merchant.Merchant;
import com.platform.name.Domain.Merchant.MerchantRR.CreateMerchantRequest;
import com.platform.name.Domain.Merchant.MerchantRR.UpdateMerchantRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/merchants")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class MerchantController {
    private final MerchantService merchantService;

    @PostMapping
    public ResponseEntity<Merchant> createMerchant(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateMerchantRequest request) {
        Merchant merchant = merchantService.createMerchant(request, jwt.getSubject());

        return ResponseEntity.ok(merchant);
    }

    @GetMapping("{merchantId}")
    public ResponseEntity<Merchant> getMerchant(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        Merchant merchant = merchantService.getMerchant(merchantId, jwt.getSubject());

        return ResponseEntity.ok(merchant);
    }

    @PatchMapping("/{merchantId}")
    public ResponseEntity<Merchant> updateMerchant(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestBody UpdateMerchantRequest request) {
        Merchant merchant = merchantService.updateMerchant(merchantId, request, jwt.getSubject());

        return ResponseEntity.ok(merchant);
    }

    @GetMapping
    public ResponseEntity<List<Merchant>> getCurrentUserMerchants(@AuthenticationPrincipal Jwt jwt) {
        List<Merchant> merchants = merchantService.getCurrentUserMerchants(jwt.getSubject());

        return ResponseEntity.ok(merchants);
    }
}
