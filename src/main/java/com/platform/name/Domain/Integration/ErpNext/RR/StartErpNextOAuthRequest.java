package com.platform.name.Domain.Integration.ErpNext.RR;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StartErpNextOAuthRequest(
        @NotBlank @Size(max = 2048) String baseUrl
) {
}
