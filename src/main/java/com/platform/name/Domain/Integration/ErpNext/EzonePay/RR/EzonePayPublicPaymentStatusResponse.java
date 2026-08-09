package com.platform.name.Domain.Integration.ErpNext.EzonePay.RR;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayPaymentStatus;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record EzonePayPublicPaymentStatusResponse(
        Long orderId,
        EzonePayPaymentStatus providerStatus,
        PaymentStatus paymentStatus,
        OrderStatus orderStatus,
        BigDecimal amountPaidOnline,
        BigDecimal cashDueOnDelivery,
        String currency,
        Instant paidAt,
        String message
) {
}
