package com.platform.name.Domain.Payment;

public record UpdateMerchantPaymentSettingsRequest(
        Boolean cashEnabled,
        Boolean bankTransferEnabled,
        String bankName,
        String accountHolderName,
        String accountNumber,
        String iban,
        String transferInstructions
) {
}
