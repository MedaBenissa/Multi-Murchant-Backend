package com.platform.name.Buisness.Store;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Store.InvalidStorefrontRequestException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Config.Storefront.StorefrontDomainProperties;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Domain.Store.StorefrontCustomDomainStatus;
import com.platform.name.Domain.Store.StorefrontRR.StorefrontCustomDomainOverviewResponse;
import com.platform.name.Domain.Store.StorefrontRR.StorefrontCustomDomainResponse;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontCustomDomainEntity;
import com.platform.name.Persistence.Entity.Store.StorefrontCustomDomainRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.IDN;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class StorefrontCustomDomainService {
    private static final int MAX_DOMAINS_PER_MERCHANT = 3;

    private final StorefrontCustomDomainRepository domainRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final StorefrontDomainProperties properties;

    @Transactional(readOnly = true)
    public StorefrontCustomDomainOverviewResponse getOverview(Long merchantId, String authProviderId) {
        requireStorefrontManager(merchantId, authProviderId);
        return new StorefrontCustomDomainOverviewResponse(
                defaultStorefrontUrl(merchantId),
                properties.isProviderConfigured(),
                domainRepository.findAllByMerchantIdOrderByCreatedAtDesc(merchantId).stream().map(this::toResponse).toList()
        );
    }

    @Transactional
    public StorefrontCustomDomainResponse requestDomain(Long merchantId, String authProviderId, String hostname) {
        requireStorefrontManager(merchantId, authProviderId);

        if (domainRepository.countByMerchantId(merchantId) >= MAX_DOMAINS_PER_MERCHANT) {
            throw new InvalidStorefrontRequestException("You can connect up to " + MAX_DOMAINS_PER_MERCHANT + " custom domains");
        }

        String canonicalHostname = normalizeHostname(hostname);
        if (domainRepository.existsByHostname(canonicalHostname)) {
            throw new InvalidStorefrontRequestException("This domain is already connected or awaiting verification");
        }

        StorefrontCustomDomainEntity entity = StorefrontCustomDomainEntity.builder()
                .merchantId(merchantId)
                .hostname(canonicalHostname)
                .status(properties.isProviderConfigured()
                        ? StorefrontCustomDomainStatus.PendingVerification
                        : StorefrontCustomDomainStatus.PendingConfiguration)
                .build();

        try {
            return toResponse(domainRepository.saveAndFlush(entity));
        } catch (DataIntegrityViolationException exception) {
            throw new InvalidStorefrontRequestException("This domain is already connected or awaiting verification");
        }
    }

    @Transactional
    public void removeDomain(Long merchantId, String authProviderId, Long domainId) {
        requireStorefrontManager(merchantId, authProviderId);
        StorefrontCustomDomainEntity domain = domainRepository.findByIdAndMerchantId(domainId, merchantId)
                .orElseThrow(() -> new InvalidStorefrontRequestException("Custom domain was not found"));
        // A provider teardown will be added with Cloudflare-for-SaaS activation.
        domainRepository.delete(domain);
    }

    /** Used by the later public-host resolver. Only provider-verified domains qualify. */
    @Transactional(readOnly = true)
    public StorefrontCustomDomainEntity findActiveDomain(String hostname) {
        return domainRepository.findByHostnameAndStatus(
                        normalizeHostnameForLookup(hostname), StorefrontCustomDomainStatus.Active)
                .orElse(null);
    }

    private StorefrontCustomDomainResponse toResponse(StorefrontCustomDomainEntity domain) {
        return new StorefrontCustomDomainResponse(
                domain.getId(), domain.getHostname(), domain.getStatus(), domain.getVerificationTarget(),
                domain.getVerifiedAt(), domain.getCreatedAt()
        );
    }

    private String defaultStorefrontUrl(Long merchantId) {
        // The merchant slug is intentionally not derived from request headers; the frontend already knows it.
        // A safe template is returned here and replaced by the frontend with its merchant slug.
        return "https://{slug}." + normalizeBaseDomain();
    }

    private String normalizeHostname(String rawHostname) {
        if (rawHostname == null) throw new InvalidStorefrontRequestException("Enter a domain such as www.example.com");
        String raw = rawHostname.trim();
        if (raw.isEmpty() || raw.length() > 253 || raw.contains("://") || raw.contains("/") || raw.contains("@") || raw.contains("*")) {
            throw new InvalidStorefrontRequestException("Enter only a domain hostname, without https:// or a path");
        }

        final String ascii;
        try {
            ascii = IDN.toASCII(raw, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            throw new InvalidStorefrontRequestException("Enter a valid public domain hostname");
        }

        if (ascii.length() > 253 || !ascii.matches("(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}")) {
            throw new InvalidStorefrontRequestException("Enter a valid public domain hostname");
        }
        if (ascii.equals(normalizeBaseDomain()) || ascii.endsWith("." + normalizeBaseDomain())) {
            throw new InvalidStorefrontRequestException("Use your own domain, not a smartmasar.net storefront address");
        }
        return ascii;
    }

    private String normalizeHostnameForLookup(String hostname) {
        try {
            return normalizeHostname(hostname);
        } catch (InvalidStorefrontRequestException exception) {
            return "";
        }
    }

    private String normalizeBaseDomain() {
        String value = properties.getBaseDomain() == null ? "smartmasar.net" : properties.getBaseDomain().trim().toLowerCase(Locale.ROOT);
        return value.isBlank() ? "smartmasar.net" : value;
    }

    private void requireStorefrontManager(Long merchantId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));
        var membership = membershipRepository.findByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active)
                .orElseThrow(() -> new MerchantAccessDeniedException("You do not have access to this merchant"));
        if (membership.getRole() == MerchantRole.Employee) {
            throw new MerchantAccessDeniedException("You are not allowed to manage storefront domains");
        }
    }
}
