package com.platform.name.Buisness.Order;

import com.platform.name.Buisness.Payment.PaymentProofService;
import com.platform.name.Domain.Order.OrderPublicRR.PublicCreateOrderRequest;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderAccessResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpVerificationResponse;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Integration.ErpNext.EzonePay.EzonePayPaymentService;
import org.springframework.stereotype.Service;

@Service
public class PublicCheckoutService {
    @org.springframework.beans.factory.annotation.Value("${PAYMENT_BRIDGE_ENABLED:false}")
    private boolean usePaymentService;
    private final OrderService orderService;
    private final EzonePayPaymentService ezonePayPaymentService;

    public PublicCheckoutService(
            OrderService orderService,
            EzonePayPaymentService ezonePayPaymentService
    ) {
        this.orderService = orderService;
        this.ezonePayPaymentService = ezonePayPaymentService;
    }

    public PublicOrderAccessResponse getPublicOrderAccess(
            String merchantSlug,
            Long orderId,
            String token,
            String revealToken
    ) {
        return orderService.getPublicOrderAccess(merchantSlug, orderId, token, revealToken);
    }

    public PublicDigitalDeliveryOtpResponse requestDigitalDeliveryOtp(String merchantSlug, Long orderId, String token) {
        return orderService.requestDigitalDeliveryOtp(merchantSlug, orderId, token);
    }

    public PublicDigitalDeliveryOtpVerificationResponse verifyDigitalDeliveryOtp(
            String merchantSlug, Long orderId, String token, String code
    ) {
        return orderService.verifyDigitalDeliveryOtp(merchantSlug, orderId, token, code);
    }

    public PublicOrderAccessResponse submitBankTransferProof(
            String merchantSlug,
            Long orderId,
            String token,
            PaymentProofService.ValidatedPaymentProof paymentProof
    ) {
        return orderService.submitPublicBankTransferProof(
                merchantSlug, orderId, token, paymentProof
        );
    }

    public PublicOrderResponse createOrder(
            String merchantSlug,
            PublicCreateOrderRequest request,
            String idempotencyKey
    ) {
        PublicOrderResponse order = orderService.createOrder(merchantSlug, request, idempotencyKey);
        if (usePaymentService || order.paymentMethod() != PaymentMethod.EzonePay) return order;
        EzonePayPaymentService.CreatedPayment payment = ezonePayPaymentService.createPaymentLink(
                merchantSlug,
                order.id(),
                order.orderAccessToken()
        );
        return order.withOnlinePayment(payment.redirectUrl(), payment.publicToken());
    }
}
