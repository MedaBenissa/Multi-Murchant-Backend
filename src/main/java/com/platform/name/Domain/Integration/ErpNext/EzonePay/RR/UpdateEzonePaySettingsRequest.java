package com.platform.name.Domain.Integration.ErpNext.EzonePay.RR;

import java.util.List;

public record UpdateEzonePaySettingsRequest(List<Integer> excludedPaymentMethodIds) {
}
