package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import java.math.BigDecimal;
import java.time.Instant;

public record DarbAssabilShippingQuoteResponse(
        String serviceId,
        BigDecimal shippingAmount,
        BigDecimal customerShippingAmount,
        String currency,
        String paymentBy,
        Instant quotedAt
) {
}
