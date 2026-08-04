package com.platform.name.Persistence.Entity.Order;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface DailyPerformanceProjection {
    LocalDate getDate();
    BigDecimal getRevenue();
    BigDecimal getGrossProfit();
    Long getOrderCount();
}
