package com.platform.name.Persistence.Entity.Order;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {
    Page<OrderEntity> findAllByMerchantIdOrderByCreatedAtDesc(Long merchantId, Pageable pageable);

    @Query("""
        SELECT DISTINCT o
        FROM OrderEntity o
        LEFT JOIN FETCH o.items
        WHERE o.id = :orderId
          AND o.merchantId = :merchantId
    """)
    Optional<OrderEntity> findDetailsByIdAndMerchantId(@Param("orderId") Long orderId, @Param("merchantId") Long merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    SELECT DISTINCT orders
    FROM OrderEntity orders
    LEFT JOIN FETCH orders.items
    WHERE orders.id = :orderId
      AND orders.merchantId = :merchantId
""")
    Optional<OrderEntity> findDetailsByIdAndMerchantIdForUpdate(@Param("orderId") Long orderId, @Param("merchantId") Long merchantId);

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
                        SELECT COALESCE(
                            SUM(paid_order.subtotal),
                            0
                        )
                        FROM orders paid_order
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                    ) AS "revenue",

                    (
                        SELECT COALESCE(
                            SUM(
                                (
                                    order_item.unit_price
                                    -
                                    order_item.unit_cost
                                )
                                *
                                order_item.quantity
                            ),
                            0
                        )
                        FROM order_items order_item
                        JOIN orders paid_order
                          ON paid_order.id = order_item.order_id
                        WHERE paid_order.merchant_id = :merchantId
                          AND paid_order.payment_status = 'Paid'
                          AND paid_order.order_status <> 'Cancelled'
                          AND order_item.unit_cost IS NOT NULL
                    ) AS "grossProfit",

                    (
                        SELECT COUNT(*)
                        FROM order_items order_item
                        JOIN orders paid_order
                          ON paid_order.id = order_item.order_id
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
                WITH requested_days AS (
                    SELECT
                        generate_series(
                            CAST(:startDate AS DATE),
                            CAST(:endDate AS DATE),
                            INTERVAL '1 day'
                        )::date AS sale_date
                ),
                daily_sales AS (
                    SELECT
                        (
                            COALESCE(
                                paid_order.paid_at,
                                paid_order.created_at
                            )
                            AT TIME ZONE 'UTC'
                        )::date AS sale_date,

                        SUM(
                            paid_order.subtotal
                        ) AS revenue

                    FROM orders paid_order

                    WHERE paid_order.merchant_id = :merchantId
                      AND paid_order.payment_status = 'Paid'
                      AND paid_order.order_status <> 'Cancelled'
                      AND (
                            COALESCE(
                                paid_order.paid_at,
                                paid_order.created_at
                            )
                            AT TIME ZONE 'UTC'
                          )::date
                          BETWEEN CAST(:startDate AS DATE)
                              AND CAST(:endDate AS DATE)

                    GROUP BY sale_date
                )

                SELECT
                    requested_days.sale_date AS "date",
                    COALESCE(
                        daily_sales.revenue,
                        0
                    ) AS "revenue"

                FROM requested_days

                LEFT JOIN daily_sales
                  ON daily_sales.sale_date =
                     requested_days.sale_date

                ORDER BY requested_days.sale_date
                """,
            nativeQuery = true
    )
    List<DailyRevenueProjection> getDailyRevenue(@Param("merchantId") Long merchantId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
}
