package com.platform.name.Buisness.Dashboard;


import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Dashboard.DailyRevenuePoint;
import com.platform.name.Domain.Dashboard.DashboardSummaryResponse;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Order.DashboardTotalsProjection;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

@RequiredArgsConstructor
@Service
public class DashboardService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(Long merchantId, String authProviderId, int days) {
        validateMerchantAccess(merchantId, authProviderId);

        if (days < 7 || days > 365) {
            throw new IllegalArgumentException("Days must be between 7 and 365");
        }

        LocalDate endDate = LocalDate.now(ZoneOffset.UTC);

        LocalDate startDate = endDate.minusDays(days - 1L);

        DashboardTotalsProjection totals = orderRepository.getDashboardTotals(merchantId);

        List<DailyRevenuePoint> sales = orderRepository.getDailyRevenue(merchantId, startDate, endDate)
                        .stream()
                        .map(point ->
                                new DailyRevenuePoint(point.getDate(), money(point.getRevenue())))
                        .toList();

        long missingCosts = totals.getMissingCostItemCount() == null ? 0 : totals.getMissingCostItemCount();

        return new DashboardSummaryResponse(totals.getOrderCount() == null ? 0 : totals.getOrderCount(),
                money(totals.getRevenue()),
                money(totals.getGrossProfit()),
                missingCosts == 0,
                sales
        );
    }

    private BigDecimal money(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private void validateMerchantAccess(Long merchantId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId)
                        .orElseThrow(() -> new UserNotFoundException("User not found"));

        boolean hasAccess = membershipRepository.existsByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active);

        if (!hasAccess) {
            throw new MerchantAccessDeniedException("You do not have access to this merchant");
        }
    }
}
