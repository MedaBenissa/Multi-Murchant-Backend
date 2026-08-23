package com.platform.name.Buisness.PlatformAdmin;

import com.platform.name.Buisness.Subscription.PlatformAdminAccessService;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.Order.PlatformMerchantOverviewProjection;
import com.platform.name.Persistence.Entity.Order.PlatformOverviewSummaryProjection;
import com.platform.name.Persistence.Entity.Order.PlatformRevenueByCurrencyProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Read-only, least-privilege platform administration reporting. The service
 * is intentionally limited to operational aggregates and merchant state; it
 * does not load customer PII, order details, payment proofs, or access links.
 */
@Service
@RequiredArgsConstructor
public class PlatformAdminOverviewService {
    private static final int MAX_PAGE_SIZE = 50;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_NUMBER = 1_000;

    private final PlatformAdminAccessService platformAdminAccessService;
    private final OrderRepository orderRepository;

    @Transactional(readOnly = true)
    public OverviewResponse getOverview(String subject, int requestedPage, int requestedSize) {
        platformAdminAccessService.requirePlatformAdmin(subject);

        int page = Math.min(Math.max(0, requestedPage), MAX_PAGE_NUMBER);
        int size = requestedSize <= 0
                ? DEFAULT_PAGE_SIZE
                : Math.min(requestedSize, MAX_PAGE_SIZE);

        Instant generatedAt = Instant.now();
        Instant sinceAt = generatedAt.minus(30, ChronoUnit.DAYS);
        PlatformOverviewSummaryProjection summary = orderRepository.getPlatformOverviewSummary(sinceAt);
        Page<PlatformMerchantOverviewProjection> merchantPage = orderRepository.getPlatformMerchantOverview(
                sinceAt,
                PageRequest.of(page, size)
        );

        return new OverviewResponse(
                generatedAt,
                new Summary(
                        number(summary == null ? null : summary.getMerchantCount()),
                        number(summary == null ? null : summary.getPublishedStorefrontCount()),
                        number(summary == null ? null : summary.getTrialingSubscriptionCount()),
                        number(summary == null ? null : summary.getActiveSubscriptionCount()),
                        number(summary == null ? null : summary.getExpiredSubscriptionCount()),
                        number(summary == null ? null : summary.getOrdersLast30Days()),
                        number(summary == null ? null : summary.getAwaitingPaymentReviewCount()),
                        number(summary == null ? null : summary.getOpenOrderCount()),
                        orderRepository.getPlatformRevenueByCurrency(sinceAt).stream()
                                .map(value -> new RevenueByCurrency(
                                        safeString(value.getCurrencyCode(), "UNKNOWN"),
                                        money(value.getRevenue())
                                ))
                                .toList()
                ),
                new MerchantPage(
                        merchantPage.getContent().stream().map(this::toMerchant).toList(),
                        merchantPage.getNumber(),
                        merchantPage.getSize(),
                        merchantPage.getTotalElements(),
                        merchantPage.getTotalPages()
                )
        );
    }

    private MerchantOverview toMerchant(PlatformMerchantOverviewProjection value) {
        return new MerchantOverview(
                value.getMerchantId(),
                safeString(value.getMerchantName(), "Unnamed merchant"),
                safeString(value.getSlug(), ""),
                safeString(value.getCurrencyCode(), "UNKNOWN"),
                safeString(value.getMerchantStatus(), "Unknown"),
                safeString(value.getStorefrontStatus(), "Not configured"),
                safeString(value.getSubscriptionStatus(), "Not started"),
                value.getTrialEndsAt(),
                value.getCurrentPeriodEndsAt(),
                number(value.getOrdersLast30Days()),
                number(value.getPaidOrdersLast30Days()),
                money(value.getPaidRevenueLast30Days()),
                number(value.getAwaitingPaymentReviewCount()),
                number(value.getOpenOrderCount()),
                value.getLastOrderAt()
        );
    }

    private long number(Long value) {
        return value == null ? 0L : value;
    }

    private BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String safeString(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    public record OverviewResponse(Instant generatedAt, Summary summary, MerchantPage merchants) {}

    public record Summary(
            long merchantCount,
            long publishedStorefrontCount,
            long trialingSubscriptionCount,
            long activeSubscriptionCount,
            long expiredSubscriptionCount,
            long ordersLast30Days,
            long awaitingPaymentReviewCount,
            long openOrderCount,
            List<RevenueByCurrency> paidRevenueLast30Days
    ) {}

    public record RevenueByCurrency(String currencyCode, BigDecimal revenue) {}

    public record MerchantPage(
            List<MerchantOverview> items,
            int page,
            int size,
            long totalItems,
            int totalPages
    ) {}

    public record MerchantOverview(
            Long merchantId,
            String merchantName,
            String slug,
            String currencyCode,
            String merchantStatus,
            String storefrontStatus,
            String subscriptionStatus,
            Instant trialEndsAt,
            Instant currentPeriodEndsAt,
            long ordersLast30Days,
            long paidOrdersLast30Days,
            BigDecimal paidRevenueLast30Days,
            long awaitingPaymentReviewCount,
            long openOrderCount,
            Instant lastOrderAt
    ) {}
}
