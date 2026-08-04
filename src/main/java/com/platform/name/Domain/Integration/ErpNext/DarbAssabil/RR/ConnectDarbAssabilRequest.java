package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConnectDarbAssabilRequest(
        @NotBlank @Size(max = 4096) String apiKey,
        @NotBlank @Size(max = 255) String accountId
) {
}
