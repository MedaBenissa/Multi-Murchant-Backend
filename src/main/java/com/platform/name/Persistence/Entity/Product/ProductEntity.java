package com.platform.name.Persistence.Entity.Product;

import com.platform.name.Domain.Product.DigitalDeliveryType;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Domain.Product.ProductType;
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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", foreignKey = @ForeignKey(name = "fk_products_category"))
    private ProductCategoryEntity category;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "slug", nullable = false, length = 180)
    private String slug;

    @Column(name = "description", nullable = false, length = 3000)
    private String description;

    @Column(name = "price", nullable = false, precision = 19, scale = 2)
    private BigDecimal price;

    @Column(name = "unit_cost", precision = 19, scale = 2)
    private BigDecimal unitCost;

    @Column(name = "stockQuantity", nullable = false)
    private Integer stockQuantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "product_type", nullable = false, length = 30)
    @Builder.Default
    private ProductType productType = ProductType.Physical;

    @Enumerated(EnumType.STRING)
    @Column(name = "digital_delivery_type", length = 30)
    private DigitalDeliveryType digitalDeliveryType;

    @Column(name = "digital_instructions", length = 4000)
    private String digitalInstructions;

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

    @ElementCollection
    @CollectionTable(name = "product_colors", joinColumns = @JoinColumn(name = "product_id"))
    @AttributeOverrides({
            @AttributeOverride(name = "name", column = @Column(name = "color_name", nullable = false, length = 80)),
            @AttributeOverride(name = "hex", column = @Column(name = "color_hex", nullable = false, length = 7)),
            @AttributeOverride(name = "sku", column = @Column(name = "color_sku", length = 120)),
            @AttributeOverride(name = "imageUrls", column = @Column(name = "color_image_urls", nullable = false, columnDefinition = "TEXT")),
            @AttributeOverride(name = "price", column = @Column(name = "color_price", nullable = false, precision = 19, scale = 2)),
            @AttributeOverride(name = "unitCost", column = @Column(name = "color_unit_cost", precision = 19, scale = 2)),
            @AttributeOverride(name = "stockQuantity", column = @Column(name = "color_stock_quantity", nullable = false))
    })
    @OrderColumn(name = "sort_order")
    @Builder.Default
    private List<ProductColorEmbeddable> colors = new ArrayList<>();

    @Column(name = "createdAt", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updatedAt", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();

        if (productType == null) productType = ProductType.Physical;
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
