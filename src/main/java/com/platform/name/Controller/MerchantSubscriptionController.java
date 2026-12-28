package com.platform.name.Controller;

import com.platform.name.Buisness.Subscription.MerchantSubscriptionService;
import com.platform.name.Domain.Subscription.SubscriptionPaymentMethod;
import com.platform.name.Domain.Subscription.SubscriptionPlanCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/merchants/{merchantId}/subscription")
public class MerchantSubscriptionController {
    private final MerchantSubscriptionService subscriptionService;

    @GetMapping
    public ResponseEntity<MerchantSubscriptionService.BillingSummary> summary(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(subscriptionService.summary(merchantId, jwt.getSubject()));
    }
    @GetMapping("/plans")
    public ResponseEntity<List<MerchantSubscriptionService.PlanResponse>> plans() { return ResponseEntity.ok(subscriptionService.plans()); }
    @GetMapping("/bank-details")
    public ResponseEntity<MerchantSubscriptionService.BankDetails> bankDetails(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(subscriptionService.bankDetails(merchantId, jwt.getSubject()));
    }
    @GetMapping("/payments")
    public ResponseEntity<List<MerchantSubscriptionService.PaymentResponse>> paymentHistory(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(subscriptionService.paymentHistory(merchantId, jwt.getSubject()));
    }
    @PostMapping("/payments")
    public ResponseEntity<MerchantSubscriptionService.PaymentStart> start(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @Valid @RequestBody StartPaymentRequest request,
            @RequestHeader(value="Idempotency-Key",required=false) String key) {
        return ResponseEntity.ok(subscriptionService.startOnline(merchantId, jwt.getSubject(), request.planCode(), request.paymentMethod(),key));
    }
    @PostMapping(value = "/payments/{paymentId}/proof", consumes = "multipart/form-data")
    public ResponseEntity<MerchantSubscriptionService.PaymentResponse> uploadProof(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long paymentId, @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(subscriptionService.uploadProof(merchantId, paymentId, jwt.getSubject(), file));
    }
    @PostMapping(value = "/bank-transfer-proofs", consumes = "multipart/form-data")
    public ResponseEntity<MerchantSubscriptionService.PaymentResponse> submitBankTransferProof(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestParam("planCode") SubscriptionPlanCode planCode,
            @RequestPart("file") MultipartFile file
    ) {
        return ResponseEntity.ok(subscriptionService.submitBankTransferProof(merchantId, jwt.getSubject(), planCode, file));
    }
    @PostMapping("/payments/{paymentId}/cancel")
    public ResponseEntity<MerchantSubscriptionService.PaymentResponse> cancelPayment(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long paymentId) {
        return ResponseEntity.ok(subscriptionService.cancelPayment(merchantId, paymentId, jwt.getSubject()));
    }
    @PostMapping("/ezone-checkouts/{checkoutId}/cancel")
    public ResponseEntity<MerchantSubscriptionService.BillingSummary> cancelEzoneCheckout(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long checkoutId) {
        return ResponseEntity.ok(subscriptionService.cancelEzoneCheckout(merchantId, checkoutId, jwt.getSubject()));
    }
    @PostMapping("/payments/{paymentId}/reconcile")
    public ResponseEntity<MerchantSubscriptionService.BillingSummary> reconcile(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long paymentId) {
        return ResponseEntity.ok(subscriptionService.reconcileEzonePayment(merchantId, paymentId, jwt.getSubject()));
    }
    public record StartPaymentRequest(@NotNull SubscriptionPlanCode planCode, @NotNull SubscriptionPaymentMethod paymentMethod) {}
}
