package com.platform.payments;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

record Operation(long merchantId, UUID operationId, String kind, String subject, long subjectId,
                 UUID captureId, BigDecimal amount, String currency, UUID correlationId) {
    Operation {
        if (merchantId <= 0 || subjectId <= 0 || operationId == null || correlationId == null
                || !("CAPTURE".equals(kind) || "REFUND".equals(kind))
                || !("ORDER".equals(subject) || "SUBSCRIPTION".equals(subject))
                || currency == null || !currency.matches("[A-Z]{3}")
                || amount == null || amount.signum() <= 0 || amount.scale() > 2
                || amount.precision() - amount.scale() > 17
                || captureId == null || operationId.equals(captureId) != "CAPTURE".equals(kind)) {
            throw new IllegalArgumentException("Invalid payment operation");
        }
        amount = amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    String fingerprint() {
        String canonical = merchantId + "|" + kind + "|" + subject + "|" + subjectId + "|" +
                captureId + "|" + amount.toPlainString() + "|" + currency;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    void checkBalance(BigDecimal remaining) {
        if (amount.compareTo(remaining) > 0) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }
}
