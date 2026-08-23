package com.platform.name.Persistence.Entity.Order;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Safe, per-merchant operational view for platform administrators.  It
 * intentionally excludes customer PII, payment proofs, tokens, and order
 * line-item details.
 */
public interface PlatformMerchantOverviewProjection {
    Long getMerchantId();

    String getMerchantName();

    String getSlug();

    String getCurrencyCode();

    String getMerchantStatus();

    String getStorefrontStatus();

    String getSubscriptionStatus();

    Instant getTrialEndsAt();

    Instant getCurrentPeriodEndsAt();

    Long getOrdersLast30Days();

    Long getPaidOrdersLast30Days();

    BigDecimal getPaidRevenueLast30Days();

    Long getAwaitingPaymentReviewCount();

    Long getOpenOrderCount();

    Instant getLastOrderAt();
}
