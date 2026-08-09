package com.platform.name.Domain.Integration.ErpNext.EzonePay.RR;

import java.time.Instant;

public record EzonePayErrorResponse(
        String code,
        String message,
        int status,
        Instant timestamp,
        String path
) {
}
