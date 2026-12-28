package com.platform.name.Persistence.Entity.Order;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {
    @EntityGraph(attributePaths = "darbAssabilShipment")
    Page<OrderEntity> findAllByMerchantIdOrderByCreatedAtDesc(Long merchantId, Pageable pageable);

    @EntityGraph(attributePaths = "darbAssabilShipment")
    List<OrderEntity> findTop5ByMerchantIdOrderByCreatedAtDesc(Long merchantId);

    @Query("""
        SELECT DISTINCT o
        FROM OrderEntity o
        LEFT JOIN FETCH o.items
        LEFT JOIN FETCH o.darbAssabilShipment
        WHERE o.id = :orderId
          AND o.merchantId = :merchantId
    """)
    Optional<OrderEntity> findDetailsByIdAndMerchantId(
            @Param("orderId") Long orderId,
            @Param("merchantId") Long merchantId
    );

    Optional<OrderEntity> findByMerchantIdAndCheckoutIdempotencyKey(
            Long merchantId,
            String checkoutIdempotencyKey
    );

    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:lockKey, 0))", nativeQuery = true)
    Integer acquirePublicCheckoutIdempotencyLock(@Param("lockKey") String lockKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o
        FROM OrderEntity o
        WHERE o.id = :orderId
          AND o.merchantId = :merchantId
    """)
    Optional<OrderEntity> findDetailsByIdAndMerchantIdForUpdate(
            @Param("orderId") Long orderId,
            @Param("merchantId") Long merchantId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrderEntity o where o.id = :orderId")
    Optional<OrderEntity> findByIdForUpdate(@Param("orderId") Long orderId);

    @Query("""
        select o.id from OrderEntity o
        where o.paymentMethod = com.platform.name.Domain.Order.PaymentMethod.BankTransfer
          and o.paymentStatus = com.platform.name.Domain.Order.PaymentStatus.AwaitingReview
          and o.orderStatus <> com.platform.name.Domain.Order.OrderStatus.Cancelled
          and not exists (select p.id from OrderPaymentProofEntity p where p.orderId = o.id)
          and o.createdAt < :cutoff
        order by o.createdAt asc
    """)
    List<Long> findUnpaidBankTransferIdsBefore(@Param("cutoff") Instant cutoff, Pageable pageable);

    @Query(
            value = """
                SELECT
                    (
                        SELECT COUNT(*)
                        FROM orders counted_order
                        WHERE counted_order.merchant_id = :merchantId
                          AND counted_order.order_status <> 'Cancelled'
                    ) AS "orderCount",
                    (
                        SELECT COALESCE(SUM(paid_order.subtotal), 0)
                        FROM orders paid_order
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                    ) AS "revenue",
                    (
                        SELECT COALESCE(
                            SUM((order_item.unit_price - order_item.unit_cost) * order_item.quantity),
                            0
                        )
                        FROM order_items order_item
                        JOIN orders paid_order ON paid_order.id = order_item.order_id
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                          AND order_item.unit_cost IS NOT NULL
                    ) AS "grossProfit",
                    (
                        SELECT COUNT(*)
                        FROM order_items order_item
                        JOIN orders paid_order ON paid_order.id = order_item.order_id
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                          AND order_item.unit_cost IS NULL
                    ) AS "missingCostItemCount"
                """,
            nativeQuery = true
    )
    DashboardTotalsProjection getDashboardTotals(@Param("merchantId") Long merchantId);

    @Query(
            value = """
                SELECT
                    (
                        SELECT COUNT(*)
                        FROM orders period_order
                        WHERE period_order.merchant_id = :merchantId
                          AND period_order.order_status <> 'Cancelled'
                          AND period_order.created_at >= :startAt
                          AND period_order.created_at < :endAt
                    ) AS "orderCount",
                    (
                        SELECT COUNT(*)
                        FROM orders paid_order
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                          AND COALESCE(paid_order.paid_at, paid_order.created_at) >= :startAt
                          AND COALESCE(paid_order.paid_at, paid_order.created_at) < :endAt
                    ) AS "paidOrderCount",
                    (
                        SELECT COALESCE(SUM(paid_order.subtotal), 0)
                        FROM orders paid_order
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                          AND COALESCE(paid_order.paid_at, paid_order.created_at) >= :startAt
                          AND COALESCE(paid_order.paid_at, paid_order.created_at) < :endAt
                    ) AS "revenue",
                    (
                        SELECT COALESCE(
                            SUM((order_item.unit_price - order_item.unit_cost) * order_item.quantity),
                            0
                        )
                        FROM order_items order_item
                        JOIN orders paid_order ON paid_order.id = order_item.order_id
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                          AND order_item.unit_cost IS NOT NULL
                          AND COALESCE(paid_order.paid_at, paid_order.created_at) >= :startAt
                          AND COALESCE(paid_order.paid_at, paid_order.created_at) < :endAt
                    ) AS "grossProfit",
                    (
                        SELECT COUNT(*)
                        FROM order_items order_item
                        JOIN orders paid_order ON paid_order.id = order_item.order_id
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                          AND order_item.unit_cost IS NULL
                          AND COALESCE(paid_order.paid_at, paid_order.created_at) >= :startAt
                          AND COALESCE(paid_order.paid_at, paid_order.created_at) < :endAt
                    ) AS "missingCostItemCount"
                """,
            nativeQuery = true
    )
    DashboardPeriodTotalsProjection getDashboardPeriodTotals(
            @Param("merchantId") Long merchantId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt
    );

    @Query(
            value = """
                WITH requested_days AS (
                    SELECT generate_series(
                        CAST(:startDate AS DATE),
                        CAST(:endDate AS DATE),
                        INTERVAL '1 day'
                    )::date AS metric_date
                ),
                daily_orders AS (
                    SELECT
                        (created_order.created_at AT TIME ZONE 'UTC')::date AS metric_date,
                        COUNT(*) AS order_count
                    FROM orders created_order
                    WHERE created_order.merchant_id = :merchantId
                      AND created_order.order_status <> 'Cancelled'
                      AND (created_order.created_at AT TIME ZONE 'UTC')::date
                          BETWEEN CAST(:startDate AS DATE) AND CAST(:endDate AS DATE)
                    GROUP BY metric_date
                ),
                daily_sales AS (
                    SELECT
                        (COALESCE(paid_order.paid_at, paid_order.created_at) AT TIME ZONE 'UTC')::date AS metric_date,
                        SUM(paid_order.subtotal) AS revenue
                    FROM orders paid_order
                    WHERE paid_order.merchant_id = :merchantId
                      AND paid_order.payment_status = 'Paid'
                      AND paid_order.order_status <> 'Cancelled'
                      AND (COALESCE(paid_order.paid_at, paid_order.created_at) AT TIME ZONE 'UTC')::date
                          BETWEEN CAST(:startDate AS DATE) AND CAST(:endDate AS DATE)
                    GROUP BY metric_date
                ),
                daily_profit AS (
                    SELECT
                        (COALESCE(paid_order.paid_at, paid_order.created_at) AT TIME ZONE 'UTC')::date AS metric_date,
                        SUM((order_item.unit_price - order_item.unit_cost) * order_item.quantity) AS gross_profit
                    FROM order_items order_item
                    JOIN orders paid_order ON paid_order.id = order_item.order_id
                    WHERE paid_order.merchant_id = :merchantId
                      AND paid_order.payment_status = 'Paid'
                      AND paid_order.order_status <> 'Cancelled'
                      AND order_item.unit_cost IS NOT NULL
                      AND (COALESCE(paid_order.paid_at, paid_order.created_at) AT TIME ZONE 'UTC')::date
                          BETWEEN CAST(:startDate AS DATE) AND CAST(:endDate AS DATE)
                    GROUP BY metric_date
                )
                SELECT
                    requested_days.metric_date AS "date",
                    COALESCE(daily_sales.revenue, 0) AS "revenue",
                    COALESCE(daily_profit.gross_profit, 0) AS "grossProfit",
                    COALESCE(daily_orders.order_count, 0) AS "orderCount"
                FROM requested_days
                LEFT JOIN daily_orders ON daily_orders.metric_date = requested_days.metric_date
                LEFT JOIN daily_sales ON daily_sales.metric_date = requested_days.metric_date
                LEFT JOIN daily_profit ON daily_profit.metric_date = requested_days.metric_date
                ORDER BY requested_days.metric_date
                """,
            nativeQuery = true
    )
    List<DailyPerformanceProjection> getDailyPerformance(
            @Param("merchantId") Long merchantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );

    @Query("""
        SELECT o.orderStatus AS status, COUNT(o) AS count
        FROM OrderEntity o
        WHERE o.merchantId = :merchantId
        GROUP BY o.orderStatus
        ORDER BY o.orderStatus
    """)
    List<OrderStatusCountProjection> getOrderStatusCounts(
            @Param("merchantId") Long merchantId
    );

    @Query("""
        SELECT o.paymentStatus AS status, COUNT(o) AS count
        FROM OrderEntity o
        WHERE o.merchantId = :merchantId
        GROUP BY o.paymentStatus
        ORDER BY o.paymentStatus
    """)
    List<PaymentStatusCountProjection> getPaymentStatusCounts(
            @Param("merchantId") Long merchantId
    );

    @Query(
            value = """
                SELECT
                    order_item.product_id AS "productId",
                    MAX(order_item.product_name) AS "productName",
                    SUM(order_item.quantity) AS "unitsSold",
                    COALESCE(SUM(order_item.line_total), 0) AS "revenue"
                FROM order_items order_item
                JOIN orders source_order ON source_order.id = order_item.order_id
                WHERE source_order.merchant_id = :merchantId
                  AND source_order.order_status <> 'Cancelled'
                  AND source_order.created_at >= :startAt
                  AND source_order.created_at < :endAt
                GROUP BY order_item.product_id
                ORDER BY SUM(order_item.quantity) DESC, SUM(order_item.line_total) DESC
                LIMIT 5
                """,
            nativeQuery = true
    )
    List<DashboardTopProductProjection> getTopProducts(
            @Param("merchantId") Long merchantId,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt
    );

    @Query(
            value = """
                WITH requested_days AS (
                    SELECT generate_series(
                        CAST(:startDate AS DATE),
                        CAST(:endDate AS DATE),
                        INTERVAL '1 day'
                    )::date AS sale_date
                ),
                daily_sales AS (
                    SELECT
                        (COALESCE(paid_order.paid_at, paid_order.created_at) AT TIME ZONE 'UTC')::date AS sale_date,
                        SUM(paid_order.subtotal) AS revenue
                    FROM orders paid_order
                    WHERE paid_order.merchant_id = :merchantId
                      AND paid_order.payment_status = 'Paid'
                      AND paid_order.order_status <> 'Cancelled'
                      AND (COALESCE(paid_order.paid_at, paid_order.created_at) AT TIME ZONE 'UTC')::date
                          BETWEEN CAST(:startDate AS DATE) AND CAST(:endDate AS DATE)
                    GROUP BY sale_date
                )
                SELECT
                    requested_days.sale_date AS "date",
                    COALESCE(daily_sales.revenue, 0) AS "revenue"
                FROM requested_days
                LEFT JOIN daily_sales ON daily_sales.sale_date = requested_days.sale_date
                ORDER BY requested_days.sale_date
                """,
            nativeQuery = true
    )
    List<DailyRevenueProjection> getDailyRevenue(
            @Param("merchantId") Long merchantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );

    /**
     * Platform-admin aggregate metrics. Keep this query independent from
     * individual customer records and do not turn it into a merchant-by-
     * merchant loop as the platform grows.
     */
    @Query(
            value = """
                SELECT
                    (SELECT COUNT(*) FROM merchants) AS "merchantCount",
                    (SELECT COUNT(*) FROM storefronts WHERE status = 'Published') AS "publishedStorefrontCount",
                    (SELECT COUNT(*) FROM merchant_subscriptions WHERE status = 'Trialing') AS "trialingSubscriptionCount",
                    (SELECT COUNT(*) FROM merchant_subscriptions WHERE status = 'Active') AS "activeSubscriptionCount",
                    (SELECT COUNT(*) FROM merchant_subscriptions WHERE status = 'Expired') AS "expiredSubscriptionCount",
                    (SELECT COUNT(*)
                     FROM orders
                     WHERE order_status <> 'Cancelled'
                       AND created_at >= :sinceAt) AS "ordersLast30Days",
                    (SELECT COUNT(*)
                     FROM orders
                     WHERE payment_status = 'AwaitingReview'
                       AND order_status <> 'Cancelled') AS "awaitingPaymentReviewCount",
                    (SELECT COUNT(*)
                     FROM orders
                     WHERE order_status IN ('Pending', 'Confirmed')) AS "openOrderCount"
                """,
            nativeQuery = true
    )
    PlatformOverviewSummaryProjection getPlatformOverviewSummary(@Param("sinceAt") Instant sinceAt);

    /**
     * Never aggregate revenue across currencies. Consumers must present each
     * currency as a separate metric rather than adding incompatible amounts.
     */
    @Query(
            value = """
                SELECT
                    COALESCE(merchant.currency_code, 'UNKNOWN') AS "currencyCode",
                    COALESCE(SUM(source_order.subtotal), 0) AS "revenue"
                FROM orders source_order
                JOIN merchants merchant ON merchant.id = source_order.merchant_id
                WHERE source_order.payment_status = 'Paid'
                  AND source_order.order_status <> 'Cancelled'
                  AND COALESCE(source_order.paid_at, source_order.created_at) >= :sinceAt
                GROUP BY merchant.currency_code
                ORDER BY merchant.currency_code ASC
                """,
            nativeQuery = true
    )
    List<PlatformRevenueByCurrencyProjection> getPlatformRevenueByCurrency(@Param("sinceAt") Instant sinceAt);

    /**
     * Bounded, paged operational overview for a platform administrator. The
     * query exposes only merchant-level state and aggregate order counts.
     */
    @Query(
            value = """
                WITH order_metrics AS (
                    SELECT
                        source_order.merchant_id,
                        COUNT(*) FILTER (
                            WHERE source_order.order_status <> 'Cancelled'
                              AND source_order.created_at >= :sinceAt
                        ) AS orders_last_30_days,
                        COUNT(*) FILTER (
                            WHERE source_order.order_status <> 'Cancelled'
                              AND source_order.payment_status = 'Paid'
                              AND COALESCE(source_order.paid_at, source_order.created_at) >= :sinceAt
                        ) AS paid_orders_last_30_days,
                        COALESCE(SUM(source_order.subtotal) FILTER (
                            WHERE source_order.order_status <> 'Cancelled'
                              AND source_order.payment_status = 'Paid'
                              AND COALESCE(source_order.paid_at, source_order.created_at) >= :sinceAt
                        ), 0) AS paid_revenue_last_30_days,
                        COUNT(*) FILTER (
                            WHERE source_order.order_status <> 'Cancelled'
                              AND source_order.payment_status = 'AwaitingReview'
                        ) AS awaiting_payment_review_count,
                        COUNT(*) FILTER (
                            WHERE source_order.order_status IN ('Pending', 'Confirmed')
                        ) AS open_order_count,
                        MAX(source_order.created_at) AS last_order_at
                    FROM orders source_order
                    GROUP BY source_order.merchant_id
                )
                SELECT
                    merchant.id AS "merchantId",
                    merchant.name AS "merchantName",
                    merchant.slug AS "slug",
                    merchant.currency_code AS "currencyCode",
                    merchant.merchant_status AS "merchantStatus",
                    storefront.status AS "storefrontStatus",
                    subscription.status AS "subscriptionStatus",
                    subscription.trial_ends_at AS "trialEndsAt",
                    subscription.current_period_ends_at AS "currentPeriodEndsAt",
                    COALESCE(metrics.orders_last_30_days, 0) AS "ordersLast30Days",
                    COALESCE(metrics.paid_orders_last_30_days, 0) AS "paidOrdersLast30Days",
                    COALESCE(metrics.paid_revenue_last_30_days, 0) AS "paidRevenueLast30Days",
                    COALESCE(metrics.awaiting_payment_review_count, 0) AS "awaitingPaymentReviewCount",
                    COALESCE(metrics.open_order_count, 0) AS "openOrderCount",
                    metrics.last_order_at AS "lastOrderAt"
                FROM merchants merchant
                LEFT JOIN storefronts storefront ON storefront.merchant_id = merchant.id
                LEFT JOIN merchant_subscriptions subscription ON subscription.merchant_id = merchant.id
                LEFT JOIN order_metrics metrics ON metrics.merchant_id = merchant.id
                ORDER BY merchant.created_at DESC, merchant.id DESC
                """,
            countQuery = "SELECT COUNT(*) FROM merchants",
            nativeQuery = true
    )
    Page<PlatformMerchantOverviewProjection> getPlatformMerchantOverview(
            @Param("sinceAt") Instant sinceAt,
            Pageable pageable
    );
}
