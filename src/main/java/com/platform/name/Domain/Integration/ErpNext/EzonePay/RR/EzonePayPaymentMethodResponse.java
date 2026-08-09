package com.platform.name.Domain.Integration.ErpNext.EzonePay.RR;

public record EzonePayPaymentMethodResponse(
        int id,
        String name,
        String logoUrl,
        boolean online,
        String method
) {
}
