package com.platform.name.Buisness.MerchantService;


import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Merchant.MerchantNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.Merchant;
import com.platform.name.Domain.Merchant.MerchantRR.CreateMerchantRequest;
import com.platform.name.Domain.Merchant.MerchantRR.UpdateMerchantRequest;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Domain.Merchant.MerchantStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipEntity;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantEntity;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MerchantService {
    private final MerchantRepository merchantRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;

    @Transactional
    public Merchant createMerchant(CreateMerchantRequest request, String authProviderId) {
        UserEntity userEntityOptional = userRepository.findByAuthProviderId(authProviderId).orElseThrow(() ->
                new UserNotFoundException("User not found"));

        String normalizedName = requireValue(request.getName(), "Name is required");

        String normalizedSlug = generateUniqueSlug(normalizedName);

        MerchantEntity merchant = MerchantEntity.builder()
                .name(normalizedName)
                .slug(normalizedSlug)
                .description(requireValue(request.getDescription(), "Description is required"))
                .category(requireValue(request.getCategory(), "Category is required"))
                .country(request.getCountry())
                .currencyCode(request.getCurrencyCode())
                .contactEmail(request.getContactEmail())
                .contactPhone(request.getContactPhone())
                .status(MerchantStatus.Active)
                .build();

        MerchantEntity savedMerchant = merchantRepository.save(merchant);

        MembershipEntity ownerMembership = MembershipEntity.builder()
                .userId(userEntityOptional.getId())
                .merchantId(savedMerchant.getId())
                .role(MerchantRole.Owner)
                .status(MembershipStatus.Active)
                .build();

        membershipRepository.save(ownerMembership);

        return MerchantConverter.convertToMerchant(savedMerchant);
    }

    @Transactional
    public Merchant getMerchant(Long merchantId, String authProviderId) {
        Optional<UserEntity> userEntity = userRepository.findByAuthProviderId(authProviderId);

        findActiveMembership(userEntity.get().getId(), merchantId);

        Optional<MerchantEntity> merchantEntity = merchantRepository.findById(merchantId);

        if (merchantEntity.isEmpty()) {
            throw new MerchantNotFoundException("Merchant not found");
        }

        return MerchantConverter.convertToMerchant(merchantEntity.get());
    }

    @Transactional
    public Merchant updateMerchant(Long merchantId, UpdateMerchantRequest request, String authProviderId) {
        Optional<UserEntity> userEntity = userRepository.findByAuthProviderId(authProviderId);

        if (userEntity.isEmpty()) {
            throw new UserNotFoundException("User not found");
        }

        MembershipEntity membershipEntity = findActiveMembership(userEntity.get().getId(), merchantId);

        if (membershipEntity.getRole() == MerchantRole.Employee) {
            throw new MerchantAccessDeniedException("You are not allowed to update this action");
        }

        Optional<MerchantEntity> merchantEntity = merchantRepository.findById(merchantId);

        updateMerchantFields(merchantEntity.get(), request);

        return MerchantConverter.convertToMerchant(merchantEntity.get());
    }

    @Transactional
    public List<Merchant> getCurrentUserMerchants(String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId).orElseThrow(() -> new UserNotFoundException("User not found"));

        List<Long> merchantIds = membershipRepository.findAllByUserIdAndStatus(user.getId(), MembershipStatus.Active)
                .stream().map(MembershipEntity::getMerchantId).toList();

        if (merchantIds.isEmpty()) {
            return List.of();
        }

        return merchantRepository.findAllById(merchantIds).stream()
                .map(MerchantConverter::convertToMerchant).toList();
    }

    private <T> T requireValue(T value, String errorMessage) {
        if (value == null) {
            throw new IllegalArgumentException(
                    errorMessage
            );
        }

        return value;
    }

    private MembershipEntity findActiveMembership(
            Long userId,
            Long merchantId
    ) {
        return membershipRepository
                .findByUserIdAndMerchantIdAndStatus(
                        userId,
                        merchantId,
                        MembershipStatus.Active
                )
                .orElseThrow(() ->
                        new MerchantNotFoundException(
                                "Merchant not found or inaccessible"
                        )
                );
    }

    private String generateUniqueSlug(
            String merchantName
    ) {
        String baseSlug = Normalizer
                .normalize(
                        merchantName,
                        Normalizer.Form.NFKC
                )
                .trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll(
                        "[^\\p{L}\\p{N}]+",
                        "-"
                )
                .replaceAll(
                        "^-+|-+$",
                        ""
                );

        if (baseSlug.isBlank()) {
            throw new IllegalArgumentException(
                    "Merchant name cannot generate a valid slug"
            );
        }

        String slug = baseSlug;
        int suffix = 2;

        while (
                merchantRepository
                        .existsBySlugIgnoreCase(slug)
        ) {
            slug =
                    baseSlug +
                            "-" +
                            suffix;

            suffix++;
        }

        return slug;
    }

    private void updateMerchantFields(
            MerchantEntity merchant,
            UpdateMerchantRequest request
    ) {
        if (request.getDescription() != null) {
            merchant.setDescription(request.getDescription());
        }

        if (request.getContactEmail() != null) {
            merchant.setContactEmail(request.getContactEmail());
        }

        if (request.getContactPhone() != null) {
            merchant.setContactPhone(request.getContactPhone());
        }
    }
}
