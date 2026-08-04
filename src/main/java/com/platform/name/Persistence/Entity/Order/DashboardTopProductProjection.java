package com.platform.name.Persistence.Entity.Order;

import java.math.BigDecimal;

public interface DashboardTopProductProjection {
    Long getProductId();
    String getProductName();
    Long getUnitsSold();
    BigDecimal getRevenue();
}
