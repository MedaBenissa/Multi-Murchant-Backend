package com.platform.name.Persistence.Entity.Order;

import java.math.BigDecimal;

public interface DashboardPeriodTotalsProjection {
    Long getOrderCount();
    Long getPaidOrderCount();
    BigDecimal getRevenue();
    BigDecimal getGrossProfit();
    Long getMissingCostItemCount();
}
