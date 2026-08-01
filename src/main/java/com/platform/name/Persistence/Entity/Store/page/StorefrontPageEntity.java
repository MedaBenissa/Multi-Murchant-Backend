package com.platform.name.Persistence.Entity.Store.page;


import com.platform.name.Domain.Store.StorefrontPageType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(
        name = "storefront_pages",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_storefront_page_type",
                        columnNames = {
                                "storefront_id",
                                "page_type"
                        }
                ),
                @UniqueConstraint(
                        name = "uk_storefront_page_slug",
                        columnNames = {
                                "storefront_id",
                                "slug"
                        }
                )
        },
        indexes = {
                @Index(
                        name = "idx_storefront_page_storefront",
                        columnList = "storefront_id"
                )
        }
)
public class StorefrontPageEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "storefront_id", nullable = false)
    private Long storefrontId;

    @Enumerated(EnumType.STRING)
    @Column(name = "page_type", nullable = false, length = 32)
    private StorefrontPageType pageType;

    @Column(name = "slug", nullable = false, length = 160)
    private String slug;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "draft_content", nullable = false, columnDefinition = "jsonb"
    )
    @Builder.Default
    private Map<String, Object> draftContent = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "published_content", columnDefinition = "jsonb")
    private Map<String, Object> publishedContent;

    @Column(name = "schema_version", nullable = false)
    @Builder.Default
    private Integer schemaVersion = 1;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void beforeInsert() {
        Instant now = Instant.now();

        if (draftContent == null) {
            draftContent = new HashMap<>();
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
