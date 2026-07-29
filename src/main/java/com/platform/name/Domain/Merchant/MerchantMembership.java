package com.platform.name.Domain.Merchant;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@AllArgsConstructor
@Builder
public class MerchantMembership {
    private Long id;
    private Long userId;
    private Long merchantId;
    private MerchantRole role;
    private MembershipStatus status;
    private Instant joinedAt;
    private Instant createdAt;
    private Instant updatedAt;
}
