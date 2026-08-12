package com.platform.name.Buisness.Store;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Store.InvalidStorefrontRequestException;
import com.platform.name.Buisness.Exceptions.Store.StorefrontDomainProviderException;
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
import com.platform.name.Integration.Cloudflare.CloudflareCustomHostnameClient;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.IDN;
import java.time.Instant;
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
    private final CloudflareCustomHostnameClient cloudflareClient;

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

        if (!properties.isProviderConfigured()) {
            StorefrontCustomDomainEntity entity = StorefrontCustomDomainEntity.builder()
                    .merchantId(merchantId)
                    .hostname(canonicalHostname)
                    .status(StorefrontCustomDomainStatus.PendingConfiguration)
                    .build();
            try {
                return toResponse(domainRepository.saveAndFlush(entity));
            } catch (DataIntegrityViolationException exception) {
                throw new InvalidStorefrontRequestException("This domain is already connected or awaiting verification");
            }
        }

        CloudflareCustomHostnameClient.ProviderHostname provider = cloudflareClient.create(canonicalHostname);
        if (!canonicalHostname.equals(provider.hostname())) {
            // The API response must identify the exact hostname we authorized.
            safelyDeleteProviderHostname(provider.id());
            throw new StorefrontDomainProviderException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Custom domain hosting is temporarily unavailable. Please try again shortly.");
        }

        StorefrontCustomDomainEntity entity = StorefrontCustomDomainEntity.builder()
                .merchantId(merchantId)
                .hostname(canonicalHostname)
                .providerHostnameId(provider.id())
                .verificationTarget(cnameTarget())
                .verificationRequestedAt(Instant.now())
                .status(statusFrom(provider))
                .verifiedAt(provider.isActive() ? Instant.now() : null)
                .build();
        try {
            return toResponse(domainRepository.saveAndFlush(entity));
        } catch (DataIntegrityViolationException exception) {
            safelyDeleteProviderHostname(provider.id());
            throw new InvalidStorefrontRequestException("This domain is already connected or awaiting verification");
        } catch (RuntimeException exception) {
            safelyDeleteProviderHostname(provider.id());
            throw exception;
        }
    }

    @Transactional
    public StorefrontCustomDomainResponse refreshDomain(Long merchantId, String authProviderId, Long domainId) {
        requireStorefrontManager(merchantId, authProviderId);
        StorefrontCustomDomainEntity domain = domainRepository.findByIdAndMerchantId(domainId, merchantId)
                .orElseThrow(() -> new InvalidStorefrontRequestException("Custom domain was not found"));
        if (!properties.isProviderConfigured() || domain.getProviderHostnameId() == null || domain.getProviderHostnameId().isBlank()) {
            throw new StorefrontDomainProviderException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Custom domain hosting is not configured yet. Please try again later.");
        }

        CloudflareCustomHostnameClient.ProviderHostname provider = cloudflareClient.get(domain.getProviderHostnameId());
        if (!domain.getHostname().equals(provider.hostname())) {
            throw new StorefrontDomainProviderException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Custom domain hosting is temporarily unavailable. Please try again shortly.");
        }
        domain.setStatus(statusFrom(provider));
        domain.setVerificationTarget(cnameTarget());
        if (provider.isActive()) {
            if (domain.getVerifiedAt() == null) domain.setVerifiedAt(Instant.now());
        } else {
            domain.setVerifiedAt(null);
        }
        return toResponse(domainRepository.save(domain));
    }

    @Transactional
    public void removeDomain(Long merchantId, String authProviderId, Long domainId) {
        requireStorefrontManager(merchantId, authProviderId);
        StorefrontCustomDomainEntity domain = domainRepository.findByIdAndMerchantId(domainId, merchantId)
                .orElseThrow(() -> new InvalidStorefrontRequestException("Custom domain was not found"));
        if (domain.getProviderHostnameId() != null && !domain.getProviderHostnameId().isBlank()) {
            if (!properties.isProviderConfigured()) {
                throw new StorefrontDomainProviderException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                        "Custom domain hosting is not configured yet. Please try again later.");
            }
            // Provider teardown happens first so a removed domain can never
            // keep routing to a merchant after it disappeared from our DB.
            cloudflareClient.delete(domain.getProviderHostnameId());
        }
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
        return "https://" + normalizeBaseDomain() + "/store/{slug}";
    }

    private StorefrontCustomDomainStatus statusFrom(CloudflareCustomHostnameClient.ProviderHostname provider) {
        if (provider.isActive()) return StorefrontCustomDomainStatus.Active;
        return provider.hasFailed() ? StorefrontCustomDomainStatus.Failed : StorefrontCustomDomainStatus.PendingVerification;
    }

    private String cnameTarget() {
        String target = properties.getCnameTarget() == null ? "" : properties.getCnameTarget().trim().toLowerCase(Locale.ROOT);
        if (target.isBlank() || target.length() > 253 || !target.matches("(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}")) {
            throw new StorefrontDomainProviderException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Custom domain hosting is not configured yet. Please try again later.");
        }
        return target;
    }

    private void safelyDeleteProviderHostname(String providerHostnameId) {
        try {
            cloudflareClient.delete(providerHostnameId);
        } catch (RuntimeException ignored) {
            // We intentionally do not disclose or log provider details here.
            // Cloudflare will retain the hostname only when an infrastructure
            // failure prevents cleanup, which an operator can review safely.
        }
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
