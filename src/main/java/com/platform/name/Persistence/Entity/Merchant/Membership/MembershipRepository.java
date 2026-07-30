package com.platform.name.Persistence.Entity.Merchant.Membership;

import com.platform.name.Domain.Merchant.MembershipStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MembershipRepository extends JpaRepository<MembershipEntity, Long> {
    Optional<MembershipEntity> findByUserIdAndMerchantIdAndStatus(Long userId, Long merchantId, MembershipStatus status);

    List<MembershipEntity> findAllByUserIdAndStatus(Long userId, MembershipStatus status);

    boolean existsByUserIdAndMerchantIdAndStatus(Long userId, Long merchantId, MembershipStatus status);
}
