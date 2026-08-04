package com.platform.name.Domain.Integration.ErpNext.RR;

import java.time.Instant;

public record ErpNextErrorResponse(
        String code,
        String message,
        int status,
        Instant timestamp
) {
}
