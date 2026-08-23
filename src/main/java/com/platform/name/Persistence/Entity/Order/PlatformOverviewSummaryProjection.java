package com.platform.name.Persistence.Entity.Order;

/**
 * Deliberately aggregate-only platform administration metrics.  Customer,
 * order, proof, and access-token data must never be returned by this view.
 */
public interface PlatformOverviewSummaryProjection {
    Long getMerchantCount();

    Long getPublishedStorefrontCount();

    Long getTrialingSubscriptionCount();

    Long getActiveSubscriptionCount();

    Long getExpiredSubscriptionCount();

    Long getOrdersLast30Days();

    Long getAwaitingPaymentReviewCount();

    Long getOpenOrderCount();
}
