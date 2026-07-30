package com.platform.name.Persistence.Entity.Order;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface DailyRevenueProjection {

    LocalDate getDate();

    BigDecimal getRevenue();
}
