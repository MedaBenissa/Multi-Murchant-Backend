package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilPaymentBy;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record UpdateDarbAssabilSettingsRequest(
        @NotBlank
        @Pattern(
                regexp = "[A-Za-z]{3}",
                message = "originCountryCode must be an ISO-3 country code"
        )
        String originCountryCode,

        @NotBlank
        @Size(max = 100)
        String originCity,

        @NotBlank
        @Size(max = 100)
        String originArea,

        @Size(max = 255)
        String originAddress,

        @DecimalMin(value = "-90.0")
        @DecimalMax(value = "90.0")
        BigDecimal originLatitude,

        @DecimalMin(value = "-180.0")
        @DecimalMax(value = "180.0")
        BigDecimal originLongitude,

        @NotBlank
        @Size(max = 255)
        String defaultServiceId,

        DarbAssabilPaymentBy defaultPaymentBy
) {
}