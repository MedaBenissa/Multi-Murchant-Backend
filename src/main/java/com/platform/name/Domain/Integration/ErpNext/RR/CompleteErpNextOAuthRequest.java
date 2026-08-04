package com.platform.name.Domain.Integration.ErpNext.RR;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CompleteErpNextOAuthRequest(
        @NotBlank @Size(max = 512) String state,
        @NotBlank @Size(max = 2048) String code
) {
}
