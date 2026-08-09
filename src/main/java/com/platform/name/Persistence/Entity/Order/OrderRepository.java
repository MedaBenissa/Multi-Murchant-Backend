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
}
