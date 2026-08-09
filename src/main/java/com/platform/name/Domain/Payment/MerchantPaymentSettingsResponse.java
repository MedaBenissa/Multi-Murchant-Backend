package com.platform.name.Domain.Payment;

import java.time.Instant;

public record MerchantPaymentSettingsResponse(
        boolean cashEnabled,
        boolean bankTransferEnabled,
        String bankName,
        String accountHolderName,
        String accountNumber,
        String iban,
        String transferInstructions,
        Instant updatedAt
) {
}
