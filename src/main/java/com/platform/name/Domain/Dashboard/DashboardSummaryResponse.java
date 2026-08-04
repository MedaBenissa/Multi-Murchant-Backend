package com.platform.name.Domain.Dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record DashboardSummaryResponse(
        int days,
        Metric revenue,
        Metric grossProfit,
        Metric orders,
        Metric averageOrderValue,
        boolean grossProfitComplete,
        InventoryHealth inventory,
        List<DailyPerformancePoint> performance,
        List<StatusCount> orderStatuses,
        List<StatusCount> paymentStatuses,
        List<StatusCount> darbStatuses,
        List<RecentOrder> recentOrders,
        List<TopProduct> topProducts,
        StorefrontHealth storefront,
        DarbHealth darb
) {
    public record Metric(
            BigDecimal current,
            BigDecimal previous,
            BigDecimal percentageChange
    ) {
    }

    public record DailyPerformancePoint(
            LocalDate date,
            BigDecimal revenue,
            BigDecimal grossProfit,
            long orderCount
    ) {
    }

    public record StatusCount(
            String status,
            long count
    ) {
    }

    public record RecentOrder(
            Long id,
            String customerName,
            BigDecimal totalAmount,
            String orderStatus,
            String paymentStatus,
            String darbStatus,
            Instant createdAt
    ) {
    }

    public record InventoryItem(
            Long id,
            String name,
            int stockQuantity,
            String status
    ) {
    }

    public record InventoryHealth(
            long totalProducts,
            long activeProducts,
            long lowStockProducts,
            long outOfStockProducts,
            List<InventoryItem> alerts
    ) {
    }

    public record TopProduct(
            Long productId,
            String productName,
            long unitsSold,
            BigDecimal revenue,
            Integer stockQuantity
    ) {
    }

    public record StorefrontHealth(
            String status,
            String setupStatus,
            String themePreset,
            Instant publishedAt,
            boolean hasUnpublishedChanges
    ) {
    }

    public record DarbHealth(
            String connectionStatus,
            Instant lastVerifiedAt,
            long createdShipments,
            long failedShipments,
            long activeShipments
    ) {
    }
}
