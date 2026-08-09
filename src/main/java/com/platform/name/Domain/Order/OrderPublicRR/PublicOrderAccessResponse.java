package com.platform.name.Domain.Order.OrderPublicRR;

import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;

import java.util.List;

public record PublicOrderAccessResponse(
        Long orderId,
        OrderStatus orderStatus,
        PaymentStatus paymentStatus,
        boolean digitalDeliveryReady,
        List<DigitalDelivery> digitalDeliveries,
        PublicOrderResponse order
) {
    public record DigitalDelivery(
            Long productId,
            String productName,
            String instructions,
            List<String> codes
    ) {}
}
