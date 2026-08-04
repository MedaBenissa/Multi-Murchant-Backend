package com.platform.name.Domain.Integration.ErpNext.RR;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateErpNextConfigurationRequest(
        @NotBlank @Size(max = 255) String company,
        @NotBlank @Size(max = 255) String warehouse,
        @NotBlank @Size(max = 255) String modeOfPayment,
        @NotBlank @Size(max = 255) String receivingAccount
) {
}
