package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;


import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilPaymentBy;

import java.math.BigDecimal;
import java.time.Instant;

public record DarbAssabilSettingsResponse(
        Long id,
        Long merchantId,
        String originCountryCode,
        String originCity,
        String originArea,
        String originAddress,
        BigDecimal originLatitude,
        BigDecimal originLongitude,
        String defaultServiceId,
        DarbAssabilPaymentBy defaultPaymentBy,
        boolean originConfigured,
        Instant createdAt,
        Instant updatedAt
) {
}
