package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipEntity;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DarbAssabilMerchantAccessService {
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;

    public DarbAssabilMerchantAccessService(
            UserRepository userRepository,
            MembershipRepository membershipRepository
    ) {
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
    }

    @Transactional(readOnly = true)
    public MembershipEntity requireIntegrationAdministrator(Long merchantId, String authProviderSubject) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderSubject)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        MembershipEntity membership = membershipRepository
                .findByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active)
                .orElseThrow(() -> new MerchantAccessDeniedException("You do not have access to this merchant"));

        if (membership.getRole() != MerchantRole.Owner && membership.getRole() != MerchantRole.Admin) {
            throw new MerchantAccessDeniedException(
                    "Only merchant owners and administrators can manage Darb Assabil connections"
            );
        }

        return membership;
    }
}
