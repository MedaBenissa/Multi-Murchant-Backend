package com.platform.name.Domain.Payment;

import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayPaymentMethodResponse;

import java.util.List;

public record PublicPaymentOptionsResponse(
        boolean cashEnabled,
        boolean bankTransferEnabled,
        String bankName,
        String accountHolderName,
        String accountNumber,
        String iban,
        String transferInstructions,
        boolean ezonePayEnabled,
        List<EzonePayPaymentMethodResponse> ezonePayMethods,
        String currency
) {
}
