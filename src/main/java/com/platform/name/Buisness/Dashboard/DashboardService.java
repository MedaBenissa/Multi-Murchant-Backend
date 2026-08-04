package com.platform.name.Buisness.Dashboard;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Dashboard.DashboardSummaryResponse;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentCreationStatus;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbStatusCountProjection;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Order.DailyPerformanceProjection;
import com.platform.name.Persistence.Entity.Order.DashboardPeriodTotalsProjection;
import com.platform.name.Persistence.Entity.Order.DashboardTopProductProjection;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontEntity;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;
import com.platform.name.Persistence.Entity.Store.page.StorefrontPageEntity;
import com.platform.name.Persistence.Entity.Store.page.StorefrontPageRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Service
public class DashboardService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final int LOW_STOCK_MAXIMUM = 5;
    private static final Set<String> TERMINAL_DARB_STATUSES = Set.of(
            "cancelled",
            "cancel-confirmed",
            "deleted",
            "completed",
            "returned"
    );

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final StorefrontRepository storefrontRepository;
    private final StorefrontPageRepository storefrontPageRepository;
    private final DarbAssabilConnectionRepository darbConnectionRepository;
    private final DarbAssabilShipmentRepository darbShipmentRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(
            Long merchantId,
            String authProviderId,
            int days
    ) {
        validateMerchantAccess(merchantId, authProviderId);

        if (days < 7 || days > 365) {
            throw new IllegalArgumentException(
                    "Days must be between 7 and 365"
            );
        }

        LocalDate endDate = LocalDate.now(ZoneOffset.UTC);
        LocalDate startDate = endDate.minusDays(days - 1L);

        Instant currentStart = startDate
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();
        Instant currentEnd = endDate
                .plusDays(1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();
        Instant previousEnd = currentStart;
        Instant previousStart = previousEnd.minus(days, ChronoUnit.DAYS);

        DashboardPeriodTotalsProjection current =
                orderRepository.getDashboardPeriodTotals(
                        merchantId,
                        currentStart,
                        currentEnd
                );
        DashboardPeriodTotalsProjection previous =
                orderRepository.getDashboardPeriodTotals(
                        merchantId,
                        previousStart,
                        previousEnd
                );

        BigDecimal currentRevenue = money(current.getRevenue());
        BigDecimal previousRevenue = money(previous.getRevenue());
        BigDecimal currentProfit = money(current.getGrossProfit());
        BigDecimal previousProfit = money(previous.getGrossProfit());
        long currentOrders = number(current.getOrderCount());
        long previousOrders = number(previous.getOrderCount());
        long currentPaidOrders = number(current.getPaidOrderCount());
        long previousPaidOrders = number(previous.getPaidOrderCount());

        BigDecimal currentAverageOrderValue = divide(
                currentRevenue,
                currentPaidOrders
        );
        BigDecimal previousAverageOrderValue = divide(
                previousRevenue,
                previousPaidOrders
        );

        List<DashboardSummaryResponse.DailyPerformancePoint> performance =
                orderRepository
                        .getDailyPerformance(
                                merchantId,
                                startDate,
                                endDate
                        )
                        .stream()
                        .map(this::performancePoint)
                        .toList();

        List<DashboardSummaryResponse.StatusCount> orderStatuses =
                orderRepository
                        .getOrderStatusCounts(merchantId)
                        .stream()
                        .map(value ->
                                new DashboardSummaryResponse.StatusCount(
                                        value.getStatus().name(),
                                        number(value.getCount())
                                )
                        )
                        .toList();

        List<DashboardSummaryResponse.StatusCount> paymentStatuses =
                orderRepository
                        .getPaymentStatusCounts(merchantId)
                        .stream()
                        .map(value ->
                                new DashboardSummaryResponse.StatusCount(
                                        value.getStatus().name(),
                                        number(value.getCount())
                                )
                        )
                        .toList();

        List<DashboardSummaryResponse.StatusCount> darbStatuses =
                darbShipmentRepository
                        .getDashboardStatusCounts(merchantId)
                        .stream()
                        .map(this::darbStatusCount)
                        .toList();

        DashboardSummaryResponse.InventoryHealth inventory =
                inventoryHealth(merchantId);

        return new DashboardSummaryResponse(
                days,
                metric(currentRevenue, previousRevenue),
                metric(currentProfit, previousProfit),
                metric(
                        BigDecimal.valueOf(currentOrders),
                        BigDecimal.valueOf(previousOrders)
                ),
                metric(
                        currentAverageOrderValue,
                        previousAverageOrderValue
                ),
                number(current.getMissingCostItemCount()) == 0,
                inventory,
                performance,
                orderStatuses,
                paymentStatuses,
                darbStatuses,
                recentOrders(merchantId),
                topProducts(
                        merchantId,
                        currentStart,
                        currentEnd
                ),
                storefrontHealth(merchantId),
                darbHealth(merchantId, darbStatuses)
        );
    }

    private DashboardSummaryResponse.DailyPerformancePoint performancePoint(
            DailyPerformanceProjection value
    ) {
        return new DashboardSummaryResponse.DailyPerformancePoint(
                value.getDate(),
                money(value.getRevenue()),
                money(value.getGrossProfit()),
                number(value.getOrderCount())
        );
    }

    private DashboardSummaryResponse.StatusCount darbStatusCount(
            DarbStatusCountProjection value
    ) {
        String status = value.getStatus() == null
                ? "created"
                : value.getStatus()
                        .trim()
                        .toLowerCase(Locale.ROOT)
                        .replace('_', '-');

        return new DashboardSummaryResponse.StatusCount(
                status,
                number(value.getCount())
        );
    }

    private DashboardSummaryResponse.InventoryHealth inventoryHealth(
            Long merchantId
    ) {
        long totalProducts = productRepository.countByMerchantId(merchantId);
        long activeProducts =
                productRepository.countByMerchantIdAndProductStatus(
                        merchantId,
                        ProductStatus.Active
                );
        long outOfStock =
                productRepository
                        .countByMerchantIdAndProductStatusAndStockQuantity(
                                merchantId,
                                ProductStatus.Active,
                                0
                        );
        long lowStock =
                productRepository
                        .countByMerchantIdAndProductStatusAndStockQuantityBetween(
                                merchantId,
                                ProductStatus.Active,
                                1,
                                LOW_STOCK_MAXIMUM
                        );

        List<DashboardSummaryResponse.InventoryItem> alerts =
                productRepository
                        .findTop5ByMerchantIdAndProductStatusAndStockQuantityLessThanEqualOrderByStockQuantityAscNameAsc(
                                merchantId,
                                ProductStatus.Active,
                                LOW_STOCK_MAXIMUM
                        )
                        .stream()
                        .map(product ->
                                new DashboardSummaryResponse.InventoryItem(
                                        product.getId(),
                                        product.getName(),
                                        Math.max(
                                                0,
                                                product.getStockQuantity()
                                        ),
                                        product.getStockQuantity() <= 0
                                                ? "OUT_OF_STOCK"
                                                : "LOW_STOCK"
                                )
                        )
                        .toList();

        return new DashboardSummaryResponse.InventoryHealth(
                totalProducts,
                activeProducts,
                lowStock,
                outOfStock,
                alerts
        );
    }

    private List<DashboardSummaryResponse.RecentOrder> recentOrders(
            Long merchantId
    ) {
        return orderRepository
                .findTop5ByMerchantIdOrderByCreatedAtDesc(merchantId)
                .stream()
                .map(order ->
                        new DashboardSummaryResponse.RecentOrder(
                                order.getId(),
                                order.getCustomerName(),
                                money(order.getTotalAmount()),
                                order.getOrderStatus().name(),
                                order.getPaymentStatus().name(),
                                darbStatus(order),
                                order.getCreatedAt()
                        )
                )
                .toList();
    }

    private String darbStatus(OrderEntity order) {
        DarbAssabilShipmentEntity shipment =
                order.getDarbAssabilShipment();

        if (shipment == null) {
            return "DARB_ASSABIL".equals(order.getShippingProvider())
                    ? "not-sent"
                    : "not-darb";
        }

        if (
                shipment.getStatus() ==
                        DarbAssabilShipmentCreationStatus.Failed
        ) {
            return "failed";
        }

        if (
                shipment.getStatus() ==
                        DarbAssabilShipmentCreationStatus.Creating
        ) {
            return "creating";
        }

        if (
                shipment.getRemoteStatus() == null ||
                shipment.getRemoteStatus().isBlank()
        ) {
            return "created";
        }

        return shipment.getRemoteStatus()
                .trim()
                .toLowerCase(Locale.ROOT)
                .replace('_', '-')
                .replace(' ', '-');
    }

    private List<DashboardSummaryResponse.TopProduct> topProducts(
            Long merchantId,
            Instant startAt,
            Instant endAt
    ) {
        List<DashboardTopProductProjection> values =
                orderRepository.getTopProducts(
                        merchantId,
                        startAt,
                        endAt
                );

        Map<Long, Integer> stockByProductId = new HashMap<>();

        if (!values.isEmpty()) {
            List<Long> productIds = values.stream()
                    .map(DashboardTopProductProjection::getProductId)
                    .filter(Objects::nonNull)
                    .toList();

            stockByProductId.putAll(
                    productRepository
                            .findAllByMerchantIdAndIdIn(
                                    merchantId,
                                    productIds
                            )
                            .stream()
                            .collect(
                                    Collectors.toMap(
                                            ProductEntity::getId,
                                            ProductEntity::getStockQuantity
                                    )
                            )
            );
        }

        return values.stream()
                .map(value ->
                        new DashboardSummaryResponse.TopProduct(
                                value.getProductId(),
                                value.getProductName(),
                                number(value.getUnitsSold()),
                                money(value.getRevenue()),
                                stockByProductId.get(value.getProductId())
                        )
                )
                .toList();
    }

    private DashboardSummaryResponse.StorefrontHealth storefrontHealth(
            Long merchantId
    ) {
        StorefrontEntity storefront = storefrontRepository
                .findByMerchantId(merchantId)
                .orElse(null);

        if (storefront == null) {
            return new DashboardSummaryResponse.StorefrontHealth(
                    "NOT_CREATED",
                    "INCOMPLETE",
                    null,
                    null,
                    false
            );
        }

        boolean themeChanged = !Objects.equals(
                storefront.getDraftThemeSettings(),
                storefront.getPublishedThemeSettings()
        );

        boolean pageChanged = storefrontPageRepository
                .findAllByStorefrontIdOrderByIdAsc(storefront.getId())
                .stream()
                .anyMatch(this::pageHasUnpublishedChanges);

        String theme = storefront.getThemePreset() == null
                ? null
                : storefront.getThemePreset().name();

        return new DashboardSummaryResponse.StorefrontHealth(
                storefront.getStatus().name(),
                storefront.getSetupStatus().name(),
                theme,
                storefront.getPublishedAt(),
                themeChanged || pageChanged
        );
    }

    private boolean pageHasUnpublishedChanges(
            StorefrontPageEntity page
    ) {
        return !Objects.equals(
                page.getDraftContent(),
                page.getPublishedContent()
        );
    }

    private DashboardSummaryResponse.DarbHealth darbHealth(
            Long merchantId,
            List<DashboardSummaryResponse.StatusCount> statuses
    ) {
        DarbAssabilConnectionEntity connection =
                darbConnectionRepository
                        .findByMerchantId(merchantId)
                        .orElse(null);

        long created =
                darbShipmentRepository.countByMerchantIdAndStatus(
                        merchantId,
                        DarbAssabilShipmentCreationStatus.Created
                );
        long failed =
                darbShipmentRepository.countByMerchantIdAndStatus(
                        merchantId,
                        DarbAssabilShipmentCreationStatus.Failed
                );
        long active = statuses.stream()
                .filter(status ->
                        !TERMINAL_DARB_STATUSES.contains(
                                status.status()
                        ) &&
                        !status.status().equals("failed")
                )
                .mapToLong(
                        DashboardSummaryResponse.StatusCount::count
                )
                .sum();

        return new DashboardSummaryResponse.DarbHealth(
                connection == null
                        ? "NOT_CONNECTED"
                        : connection.getStatus().name(),
                connection == null
                        ? null
                        : connection.getLastVerifiedAt(),
                created,
                failed,
                active
        );
    }

    private DashboardSummaryResponse.Metric metric(
            BigDecimal current,
            BigDecimal previous
    ) {
        return new DashboardSummaryResponse.Metric(
                money(current),
                money(previous),
                percentageChange(current, previous)
        );
    }

    private BigDecimal percentageChange(
            BigDecimal current,
            BigDecimal previous
    ) {
        BigDecimal safeCurrent = money(current);
        BigDecimal safePrevious = money(previous);

        if (safePrevious.compareTo(BigDecimal.ZERO) == 0) {
            return safeCurrent.compareTo(BigDecimal.ZERO) == 0
                    ? BigDecimal.ZERO
                    : new BigDecimal("100.0");
        }

        return safeCurrent
                .subtract(safePrevious)
                .divide(safePrevious, 6, RoundingMode.HALF_UP)
                .multiply(new BigDecimal("100"))
                .setScale(1, RoundingMode.HALF_UP);
    }

    private BigDecimal divide(
            BigDecimal value,
            long divisor
    ) {
        if (divisor <= 0) {
            return ZERO;
        }

        return money(value).divide(
                BigDecimal.valueOf(divisor),
                2,
                RoundingMode.HALF_UP
        );
    }

    private BigDecimal money(BigDecimal value) {
        return value == null
                ? ZERO
                : value.setScale(2, RoundingMode.HALF_UP);
    }

    private long number(Long value) {
        return value == null ? 0 : value;
    }

    private void validateMerchantAccess(
            Long merchantId,
            String authProviderId
    ) {
        UserEntity user = userRepository
                .findByAuthProviderId(authProviderId)
                .orElseThrow(() ->
                        new UserNotFoundException(
                                "User not found"
                        )
                );

        boolean hasAccess = membershipRepository
                .existsByUserIdAndMerchantIdAndStatus(
                        user.getId(),
                        merchantId,
                        MembershipStatus.Active
                );

        if (!hasAccess) {
            throw new MerchantAccessDeniedException(
                    "You do not have access to this merchant"
            );
        }
    }
}
