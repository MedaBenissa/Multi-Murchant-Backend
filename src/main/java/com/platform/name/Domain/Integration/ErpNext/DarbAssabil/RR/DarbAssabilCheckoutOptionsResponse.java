package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import java.math.BigDecimal;
import java.util.List;

public record DarbAssabilCheckoutOptionsResponse(
        boolean enabled,
        String countryCode,
        List<CityOption> cities
) {
    public static DarbAssabilCheckoutOptionsResponse disabled() {
        return new DarbAssabilCheckoutOptionsResponse(false, null, List.of());
    }

    public record CityOption(
            String city,
            List<AreaOption> areas
    ) {
    }

    public record AreaOption(
            String branchId,
            String area,
            BigDecimal latitude,
            BigDecimal longitude
    ) {
    }
}