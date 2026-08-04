package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import java.util.List;

public record DarbAssabilShippingQuoteRequest(
        String destinationBranchId,
        String destinationCity,
        String destinationArea,
        String destinationAddress,
        List<Item> items
) {
    public record Item(
            Long productId,
            Integer quantity
    ) {
    }
}