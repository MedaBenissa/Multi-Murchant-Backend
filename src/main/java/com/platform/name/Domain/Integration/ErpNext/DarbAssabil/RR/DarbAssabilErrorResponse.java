package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import java.time.Instant;

public record DarbAssabilErrorResponse(
        String code,
        String message,
        int status,
        Instant timestamp
) {
}
