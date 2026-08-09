package com.platform.name.Domain.Order.OrderPublicRR;

import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PublicOrderResponse(
        Long id,
        Long customerId,
        String customerName,
        String customerEmail,
        String customerPhone,
        String shippingProvider,
        String destinationBranchId,
        String destinationCountryCode,
        String destinationCity,
        String destinationArea,
        String destinationAddress,
        String destinationGoogleMapsUrl,
        BigDecimal destinationLatitude,
        BigDecimal destinationLongitude,
        String notes,
        OrderStatus orderStatus,
        PaymentMethod paymentMethod,
        PaymentStatus paymentStatus,
        boolean paymentProofSubmitted,
        BigDecimal subtotal,
        BigDecimal shippingAmount,
        BigDecimal totalAmount,
        BigDecimal amountDueNow,
        BigDecimal cashDueOnDelivery,
        String currency,
        List<Item> items,
        Instant createdAt,
        String paymentRedirectUrl,
        String paymentStatusToken,
        String orderAccessToken,
        String receiptUrl
) {
    public PublicOrderResponse withOnlinePayment(String redirectUrl, String statusToken) {
        return new PublicOrderResponse(
                id, customerId, customerName, customerEmail, customerPhone, shippingProvider,
                destinationBranchId, destinationCountryCode, destinationCity, destinationArea,
                destinationAddress, destinationGoogleMapsUrl, destinationLatitude, destinationLongitude, notes, orderStatus,
                paymentMethod, paymentStatus, paymentProofSubmitted, subtotal, shippingAmount,
                totalAmount, amountDueNow, cashDueOnDelivery, currency, items, createdAt,
                redirectUrl, statusToken, orderAccessToken, receiptUrl
        );
    }

    public record Item(
            Long productId,
            String productName,
            String colorName,
            String colorHex,
            String colorSku,
            String colorImageUrl,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal lineTotal,
            ProductType productType,
            String digitalInstructions
    ) {
    }
}
