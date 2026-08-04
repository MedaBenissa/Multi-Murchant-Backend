package com.platform.name.Persistence.Entity.Product;

import com.platform.name.Domain.Product.ProductStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;


@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Entity
@Table(
        name = "products",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_product_merchant_slug",
                        columnNames = {
                                "merchant_id",
                                "slug"
                        }
                )
        }
)
public class ProductEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "Id")
    private Long id;

    @Column(
            name = "merchant_id",
            nullable = false
    )
    private Long merchantId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "slug", nullable = false, length = 180)
    private String slug;

    @Column(name = "description", nullable = false)
    private String description;

    @Column(name = "price", nullable = false, precision = 19, scale = 2)
    private BigDecimal price;

    @Column(name = "unit_cost", precision = 19, scale = 2)
    private BigDecimal unitCost;

    @Column(name = "stockQuantity", nullable = false)
    private Integer stockQuantity;

    @Column(name = "width_cm", nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal widthCM = new BigDecimal("10.00");

    @Column(name = "height_cm", nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal heightCM = new BigDecimal("10.00");

    @Column(name = "length_cm", nullable = false, precision = 19, scale = 2)
    @Builder.Default
    private BigDecimal lengthCM = new BigDecimal("10.00");

    @Column(name = "fragile", nullable = false)
    @Builder.Default
    private boolean fragile = false;

    @Column(name = "allow_inspection", nullable = false)
    @Builder.Default
    private boolean allowInspection = false;

    @Column(name = "allow_testing", nullable = false)
    @Builder.Default
    private boolean allowTesting = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "productStatus", nullable = false)
    private ProductStatus productStatus;

    @Column(name = "featured", nullable = false)
    @Builder.Default
    private boolean featured = false;

    @ElementCollection
    @CollectionTable(
            name = "product_images",
            joinColumns = @JoinColumn(
                    name = "product_id"
            )
    )
    @OrderColumn(name = "sort_order")
    @Column(
            name = "image_url",
            nullable = false,
            length = 1000
    )
    @Builder.Default
    private List<String> images = new ArrayList<>();

    @Column(name = "createdAt", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updatedAt", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();

        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
