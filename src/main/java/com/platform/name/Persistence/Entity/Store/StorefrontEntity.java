package com.platform.name.Persistence.Entity.Store;


import com.platform.name.Domain.Store.StorefrontLayoutPreset;
import com.platform.name.Domain.Store.StorefrontSetupStatus;
import com.platform.name.Domain.Store.StorefrontStatus;
import com.platform.name.Domain.Store.StorefrontThemePreset;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Entity
@Table(
        name = "storefronts",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_storefront_merchant",
                        columnNames = "merchant_id"
                )
        },
        indexes = {
                @Index(
                        name = "idx_storefront_merchant",
                        columnList = "merchant_id"
                ),
                @Index(
                        name = "idx_storefront_status",
                        columnList = "status"
                )
        }
)
public class StorefrontEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private StorefrontStatus status = StorefrontStatus.Draft;

    @Enumerated(EnumType.STRING)
    @Column(name = "setup_status", nullable = false)
    @Builder.Default
    private StorefrontSetupStatus setupStatus = StorefrontSetupStatus.InProgress;

    @Enumerated(EnumType.STRING)
    @Column(name = "layout_preset", length = 40)
    private StorefrontLayoutPreset layoutPreset;

    @Enumerated(EnumType.STRING)
    @Column(name = "theme_preset", length = 40)
    private StorefrontThemePreset ThemePreset;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "theme_settings", columnDefinition = "jsonb")
    @Builder.Default
    private Map<String, Object> draftThemeSettings = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(
            name = "published_theme_settings",
            columnDefinition = "jsonb"
    )
    private Map<String, Object> publishedThemeSettings;

    @Column(name = "schema_version", nullable = false)
    @Builder.Default
    private Integer schemaVersion = 1;

    @Column(name = "setup_completed_at")
    private Instant setupCompletedAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    @Column(
            name = "updated_at",
            nullable = false
    )
    private Instant updatedAt;

    @PrePersist
    protected void beforeInsert() {
        Instant now = Instant.now();

        if (status == null) {
            status = StorefrontStatus.Draft;
        }

        if (setupStatus == null) {
            setupStatus =
                    StorefrontSetupStatus.InProgress;
        }

        if (draftThemeSettings == null) {
            draftThemeSettings =
                    new HashMap<>();
        }

        if (schemaVersion == null) {
            schemaVersion = 1;
        }

        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void beforeUpdate() {
        updatedAt = Instant.now();
    }
}
