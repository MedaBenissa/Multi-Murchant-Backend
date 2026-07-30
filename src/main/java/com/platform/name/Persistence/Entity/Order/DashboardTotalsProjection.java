package com.platform.name.Persistence.Entity.Order;

import java.math.BigDecimal;

public interface DashboardTotalsProjection {
    Long getOrderCount();

    BigDecimal getRevenue();

    BigDecimal getGrossProfit();

    Long getMissingCostItemCount();
}
