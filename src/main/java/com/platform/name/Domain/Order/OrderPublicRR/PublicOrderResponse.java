package com.platform.name.Domain.Order.OrderPublicRR;

import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;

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
        BigDecimal destinationLatitude,
        BigDecimal destinationLongitude,
        String notes,
        OrderStatus orderStatus,
        PaymentStatus paymentStatus,
        BigDecimal subtotal,
        BigDecimal shippingAmount,
        BigDecimal totalAmount,
        String currency,
        List<Item> items,
        Instant createdAt
) {
    public record Item(
            Long productId,
            String productName,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal lineTotal
    ) {
    }
}