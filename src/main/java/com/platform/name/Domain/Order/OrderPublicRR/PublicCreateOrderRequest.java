package com.platform.name.Domain.Order.OrderPublicRR;

import java.util.List;

public record PublicCreateOrderRequest(
        String customerName,
        String customerEmail,
        String customerPhone,
        String destinationBranchId,
        String destinationCity,
        String destinationArea,
        String destinationAddress,
        String notes,
        List<Item> items
) {
    public record Item(
            Long productId,
            Integer quantity
    ) {
    }
}