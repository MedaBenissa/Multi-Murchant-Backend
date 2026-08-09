package com.platform.name.Controller;

import com.platform.name.Buisness.Order.PublicCheckoutService;
import com.platform.name.Buisness.Payment.PaymentProofService;
import com.platform.name.Buisness.Security.PublicRequestRateLimiter;
import com.platform.name.Domain.Order.OrderPublicRR.PublicCreateOrderRequest;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderAccessResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpVerificationResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpVerifyRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/public/storefronts")
@RequiredArgsConstructor
public class PublicOrderController {
    private final PublicCheckoutService checkoutService;
    private final PaymentProofService paymentProofService;
    private final PublicRequestRateLimiter publicRequestRateLimiter;

    @GetMapping("/{merchantSlug}/orders/{orderId}/access")
    public ResponseEntity<PublicOrderAccessResponse> accessOrder(
            @PathVariable String merchantSlug,
            @PathVariable Long orderId,
            @RequestHeader("X-Order-Access-Token") String token,
            @RequestHeader(value = "X-Digital-Delivery-Token", required = false) String revealToken,
            HttpServletRequest request
    ) {
        publicRequestRateLimiter.check(request, "order-access", 90);
        return ResponseEntity.ok(checkoutService.getPublicOrderAccess(merchantSlug, orderId, token, revealToken));
    }

    @PostMapping("/{merchantSlug}/orders/{orderId}/digital-delivery/verification")
    public ResponseEntity<PublicDigitalDeliveryOtpResponse> requestDigitalDeliveryVerification(
            @PathVariable String merchantSlug,
            @PathVariable Long orderId,
            @RequestHeader("X-Order-Access-Token") String token,
            HttpServletRequest request
    ) {
        publicRequestRateLimiter.check(request, "digital-delivery-otp", 4);
        return ResponseEntity.ok(checkoutService.requestDigitalDeliveryOtp(merchantSlug, orderId, token));
    }

    @PostMapping("/{merchantSlug}/orders/{orderId}/digital-delivery/verification/confirm")
    public ResponseEntity<PublicDigitalDeliveryOtpVerificationResponse> verifyDigitalDeliveryVerification(
            @PathVariable String merchantSlug,
            @PathVariable Long orderId,
            @RequestHeader("X-Order-Access-Token") String token,
            @RequestBody PublicDigitalDeliveryOtpVerifyRequest body,
            HttpServletRequest request
    ) {
        publicRequestRateLimiter.check(request, "digital-delivery-otp-verify", 8);
        return ResponseEntity.ok(checkoutService.verifyDigitalDeliveryOtp(
                merchantSlug, orderId, token, body == null ? null : body.code()
        ));
    }

    @PostMapping(
            value = "/{merchantSlug}/orders/{orderId}/payment-proof",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<PublicOrderAccessResponse> submitBankTransferPaymentProof(
            @PathVariable String merchantSlug,
            @PathVariable Long orderId,
            @RequestHeader("X-Order-Access-Token") String token,
            @RequestPart("paymentProof") MultipartFile paymentProof,
            HttpServletRequest request
    ) {
        publicRequestRateLimiter.check(request, "payment-proof", 8);
        PaymentProofService.ValidatedPaymentProof validatedProof =
                paymentProofService.validateUpload(paymentProof);
        return ResponseEntity.ok(
                checkoutService.submitBankTransferProof(
                        merchantSlug, orderId, token, validatedProof
                )
        );
    }

    @PostMapping(
            value = "/{merchantSlug}/orders",
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<PublicOrderResponse> createOrder(
            @PathVariable String merchantSlug,
            @RequestBody PublicCreateOrderRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            HttpServletRequest servletRequest
    ) {
        publicRequestRateLimiter.check(servletRequest, "create-order", 12);
        PublicOrderResponse order = checkoutService.createOrder(merchantSlug, request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }
}
