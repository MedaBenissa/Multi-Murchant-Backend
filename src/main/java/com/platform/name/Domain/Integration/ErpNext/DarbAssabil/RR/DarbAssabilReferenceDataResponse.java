package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record DarbAssabilReferenceDataResponse(
        List<BranchOption> branches,
        List<ServiceRateOption> serviceRates,
        ServiceRatesStatus serviceRatesStatus,
        Instant fetchedAt,
        Instant expiresAt
) {
    public enum ServiceRatesStatus {
        AVAILABLE,
        PICKUP_DETAILS_REQUIRED,
        UNAVAILABLE
    }

    public record BranchOption(
            String id,
            String branchGroup,
            String branchCode,
            String countryCode,
            String city,
            String area,
            String currency,
            List<AreaOption> areas
    ) {
    }

    public record AreaOption(
            String area,
            BigDecimal deliveryRate,
            BigDecimal pickupRate,
            BigDecimal latitude,
            BigDecimal longitude
    ) {
    }

    public record ServiceRateOption(
            String id,
            String title,
            Integer priority,
            List<String> attributes,
            String currency,
            BigDecimal amount,
            boolean primary
    ) {
    }
}
