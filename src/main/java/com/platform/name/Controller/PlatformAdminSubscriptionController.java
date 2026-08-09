package com.platform.name.Controller;

import com.platform.name.Buisness.Subscription.MerchantSubscriptionService;
import com.platform.name.Buisness.Subscription.PlatformAdminAccessService;
import com.platform.name.Domain.Subscription.SubscriptionPlanCode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.http.ContentDisposition;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/platform-admin/subscriptions")
public class PlatformAdminSubscriptionController {
    private final MerchantSubscriptionService subscriptionService;
    private final PlatformAdminAccessService platformAdminAccessService;
    @GetMapping("/plans")
    public ResponseEntity<List<MerchantSubscriptionService.PlanResponse>> plans(@AuthenticationPrincipal Jwt jwt) {
        platformAdminAccessService.requirePlatformAdmin(jwt.getSubject());
        return ResponseEntity.ok(subscriptionService.plans());
    }
    @PatchMapping("/plans/{code}")
    public ResponseEntity<MerchantSubscriptionService.PlanResponse> updatePlan(@AuthenticationPrincipal Jwt jwt, @PathVariable SubscriptionPlanCode code, @RequestBody UpdatePlanRequest request) {
        return ResponseEntity.ok(subscriptionService.updatePlan(code, jwt.getSubject(), request.price(), request.active()));
    }
    @GetMapping("/payments/review")
    public ResponseEntity<List<MerchantSubscriptionService.PaymentResponse>> payments(@AuthenticationPrincipal Jwt jwt) { return ResponseEntity.ok(subscriptionService.adminPayments(jwt.getSubject())); }
    @GetMapping("/payments")
    public ResponseEntity<MerchantSubscriptionService.AdminPaymentPage> paymentHistory(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) { return ResponseEntity.ok(subscriptionService.adminPaymentHistory(jwt.getSubject(), page, size)); }
    @PostMapping("/payments/{paymentId}/approve")
    public ResponseEntity<Void> approve(@AuthenticationPrincipal Jwt jwt, @PathVariable Long paymentId) { subscriptionService.approve(paymentId, jwt.getSubject()); return ResponseEntity.noContent().build(); }
    @PostMapping("/payments/{paymentId}/reject")
    public ResponseEntity<Void> reject(@AuthenticationPrincipal Jwt jwt, @PathVariable Long paymentId) { subscriptionService.reject(paymentId, jwt.getSubject()); return ResponseEntity.noContent().build(); }
    @GetMapping("/bank-details")
    public ResponseEntity<MerchantSubscriptionService.BankDetails> bankDetails(@AuthenticationPrincipal Jwt jwt) { return ResponseEntity.ok(subscriptionService.adminBankDetails(jwt.getSubject())); }
    @PutMapping("/bank-details")
    public ResponseEntity<MerchantSubscriptionService.BankDetails> updateBankDetails(@AuthenticationPrincipal Jwt jwt, @RequestBody MerchantSubscriptionService.BankDetails request) { return ResponseEntity.ok(subscriptionService.updateBankDetails(jwt.getSubject(), request)); }
    @GetMapping("/payments/{paymentId}/proof")
    public ResponseEntity<byte[]> proof(@AuthenticationPrincipal Jwt jwt, @PathVariable Long paymentId) {
        MerchantSubscriptionService.ProofFile proof = subscriptionService.loadProofForAdmin(paymentId, jwt.getSubject());
        MediaType type = MediaType.parseMediaType(proof.contentType());
        return ResponseEntity.ok().contentType(type).header("Cache-Control", "no-store")
                .header("Content-Disposition", ContentDisposition.inline().filename(proof.fileName()).build().toString()).body(proof.bytes());
    }
    public record UpdatePlanRequest(BigDecimal price, Boolean active) {}
}
