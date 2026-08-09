package com.platform.name.Persistence.Entity.Store;

import com.platform.name.Domain.Store.StorefrontCustomDomainStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "storefront_custom_domains", indexes = {
        @Index(name = "idx_storefront_custom_domains_merchant", columnList = "merchant_id"),
        @Index(name = "idx_storefront_custom_domains_status", columnList = "status")
})
public class StorefrontCustomDomainEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    /** Canonical lower-case ASCII hostname, never a URL or wildcard. */
    @Column(name = "hostname", nullable = false, unique = true, length = 253)
    private String hostname;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    @Builder.Default
    private StorefrontCustomDomainStatus status = StorefrontCustomDomainStatus.PendingConfiguration;

    @Column(name = "provider_hostname_id", length = 120)
    private String providerHostnameId;

    @Column(name = "verification_target", length = 512)
    private String verificationTarget;

    @Column(name = "verification_requested_at")
    private Instant verificationRequestedAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void beforeInsert() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
        if (status == null) status = StorefrontCustomDomainStatus.PendingConfiguration;
    }

    @PreUpdate
    void beforeUpdate() {
        updatedAt = Instant.now();
    }
}
