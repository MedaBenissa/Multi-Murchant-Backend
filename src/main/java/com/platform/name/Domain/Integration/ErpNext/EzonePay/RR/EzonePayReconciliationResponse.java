package com.platform.name.Domain.Integration.ErpNext.EzonePay.RR;

public record EzonePayReconciliationResponse(
        int inspected,
        int paid,
        int expired,
        int failed
) {
}
