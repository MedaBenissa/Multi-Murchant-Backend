package com.platform.name.Persistence.Entity.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextConnectionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "erpnext_connections")
public class ErpNextConnectionEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "merchant_id", nullable = false, unique = true)
    private Long merchantId;

    @Column(name = "base_url", nullable = false, length = 2048)
    private String baseUrl;

    @Column(name = "oauth_client_id", nullable = false, length = 255)
    private String oauthClientId;

    @Column(name = "encrypted_access_token", nullable = false, columnDefinition = "TEXT")
    private String encryptedAccessToken;

    @Column(name = "encrypted_refresh_token", columnDefinition = "TEXT")
    private String encryptedRefreshToken;

    @Column(name = "access_token_expires_at")
    private Instant accessTokenExpiresAt;

    @Column(name = "granted_scope", length = 1000)
    private String grantedScope;

    @Column(name = "remote_user_id", nullable = false, length = 255)
    private String remoteUserId;

    @Column(name = "remote_user_email", length = 320)
    private String remoteUserEmail;

    @Column(name = "remote_user_name", length = 255)
    private String remoteUserName;

    @Column(name = "selected_company", length = 255)
    private String selectedCompany;

    @Column(name = "selected_warehouse", length = 255)
    private String selectedWarehouse;

    @Column(name = "selected_payment_mode", length = 255)
    private String selectedPaymentMode;

    @Column(name = "selected_receiving_account", length = 255)
    private String selectedReceivingAccount;

    @Column(name = "selected_receiving_account_currency", length = 20)
    private String selectedReceivingAccountCurrency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private ErpNextConnectionStatus status;

    @Column(name = "last_verified_at", nullable = false)
    private Instant lastVerifiedAt;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
        if (version == null) {
            version = 0L;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
