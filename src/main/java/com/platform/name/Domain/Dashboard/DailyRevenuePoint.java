package com.platform.name.Domain.Dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyRevenuePoint(
        LocalDate date,
        BigDecimal revenue
) {
}
