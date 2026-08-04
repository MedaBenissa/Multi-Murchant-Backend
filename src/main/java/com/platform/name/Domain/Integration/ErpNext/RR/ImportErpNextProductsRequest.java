package com.platform.name.Domain.Integration.ErpNext.RR;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ImportErpNextProductsRequest(
        @NotEmpty @Size(max = 100) List<@Size(min = 1, max = 140) String> itemCodes
) {
}
