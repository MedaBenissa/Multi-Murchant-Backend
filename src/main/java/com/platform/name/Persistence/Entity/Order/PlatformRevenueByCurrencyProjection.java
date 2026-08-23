package com.platform.name.Persistence.Entity.Order;

import java.math.BigDecimal;

/** Aggregate paid sales only; currencies are never combined. */
public interface PlatformRevenueByCurrencyProjection {
    String getCurrencyCode();

    BigDecimal getRevenue();
}
