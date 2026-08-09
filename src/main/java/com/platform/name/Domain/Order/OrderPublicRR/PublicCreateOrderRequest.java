package com.platform.name.Domain.Order.OrderPublicRR;

import com.platform.name.Domain.Order.PaymentMethod;

import java.util.List;

public record PublicCreateOrderRequest(
        String customerName,
        String customerEmail,
        String customerPhone,
        String destinationBranchId,
        String destinationCity,
        String destinationArea,
        String destinationAddress,
        String destinationGoogleMapsUrl,
        String notes,
        PaymentMethod paymentMethod,
        List<Item> items
) {
    public record Item(
            Long productId,
            Integer quantity,
            String colorHex
    ) {
    }
}
