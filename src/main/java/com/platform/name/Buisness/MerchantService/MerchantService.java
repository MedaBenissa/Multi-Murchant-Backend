package com.platform.name.Buisness.MerchantService;


import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Merchant.MerchantNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Buisness.Subscription.MerchantSubscriptionService;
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
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class MerchantService {
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,190}$");
    private final MerchantRepository merchantRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final MerchantSubscriptionService merchantSubscriptionService;

    @Transactional
    public Merchant createMerchant(CreateMerchantRequest request, String authProviderId) {
        UserEntity userEntityOptional = userRepository.findByAuthProviderId(authProviderId).orElseThrow(() ->
                new UserNotFoundException("User not found"));

        if (request == null) throw new IllegalArgumentException("Merchant details are required");
        String normalizedName = requireText(request.getName(), "Name is required", 160);

        String normalizedSlug = generateUniqueSlug(normalizedName);

        MerchantEntity merchant = MerchantEntity.builder()
                .name(normalizedName)
                .slug(normalizedSlug)
                .description(requireText(request.getDescription(), "Description is required", 255))
                .category(requireValue(request.getCategory(), "Category is required"))
                .country(requireText(request.getCountry(), "Country is required", 100))
                .currencyCode(normalizeCurrency(request.getCurrencyCode()))
                .contactEmail(normalizeEmail(request.getContactEmail()))
                .contactPhone(requireText(request.getContactPhone(), "Contact phone is required", 40))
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
        merchantSubscriptionService.startTrial(savedMerchant.getId());

        return MerchantConverter.convertToMerchant(savedMerchant);
    }

    @Transactional
    public Merchant getMerchant(Long merchantId, String authProviderId) {
        UserEntity userEntity = userRepository.findByAuthProviderId(authProviderId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        findActiveMembership(userEntity.getId(), merchantId);

        Optional<MerchantEntity> merchantEntity = merchantRepository.findById(merchantId);

        if (merchantEntity.isEmpty()) {
            throw new MerchantNotFoundException("Merchant not found");
        }

        return MerchantConverter.convertToMerchant(merchantEntity.orElseThrow(
                () -> new MerchantNotFoundException("Merchant not found")
        ));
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

        if (request == null) throw new IllegalArgumentException("Merchant details are required");
        Optional<MerchantEntity> merchantEntity = merchantRepository.findById(merchantId);

        updateMerchantFields(merchantEntity.orElseThrow(
                () -> new MerchantNotFoundException("Merchant not found")
        ), request);

        return MerchantConverter.convertToMerchant(merchantEntity.orElseThrow(
                () -> new MerchantNotFoundException("Merchant not found")
        ));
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

    private String requireText(String value, String errorMessage, int maximumLength) {
        if (value == null) throw new IllegalArgumentException(errorMessage);
        String normalized = value.trim();
        if (normalized.isEmpty() || normalized.length() > maximumLength) throw new IllegalArgumentException(errorMessage);
        return normalized;
    }

    private String normalizeCurrency(String value) {
        String normalized = requireText(value, "Currency is required", 3).toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z]{3}")) throw new IllegalArgumentException("Currency must be a three-letter code");
        return normalized;
    }

    private String normalizeEmail(String value) {
        String normalized = requireText(value, "Contact email is required", 254).toLowerCase(Locale.ROOT);
        if (!EMAIL_PATTERN.matcher(normalized).matches()) throw new IllegalArgumentException("Enter a valid contact email");
        return normalized;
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
            merchant.setDescription(requireText(request.getDescription(), "Description is invalid", 255));
        }

        if (request.getContactEmail() != null) {
            merchant.setContactEmail(normalizeEmail(request.getContactEmail()));
        }

        if (request.getContactPhone() != null) {
            merchant.setContactPhone(requireText(request.getContactPhone(), "Contact phone is invalid", 40));
        }
    }
}
