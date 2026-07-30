package com.platform.name.Domain.Dashboard;

import java.math.BigDecimal;
import java.util.List;

public record DashboardSummaryResponse(
        long orderCount,
        BigDecimal revenue,
        BigDecimal grossProfit,
        boolean grossProfitComplete,
        List<DailyRevenuePoint> sales
) {
}