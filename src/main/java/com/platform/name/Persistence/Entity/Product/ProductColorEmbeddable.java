package com.platform.name.Persistence.Entity.Product;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Embeddable
public class ProductColorEmbeddable {
    @Column(name = "color_name", nullable = false, length = 80)
    private String name;

    @Column(name = "color_hex", nullable = false, length = 7)
    private String hex;

    @Column(name = "color_sku", length = 120)
    private String sku;

    @Convert(converter = StringListJsonConverter.class)
    @Column(name = "color_image_urls", nullable = false, columnDefinition = "TEXT")
    private List<String> imageUrls = new ArrayList<>();

    @Column(name = "color_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal price;

    @Column(name = "color_unit_cost", precision = 19, scale = 2)
    private BigDecimal unitCost;

    @Column(name = "color_stock_quantity", nullable = false)
    private int stockQuantity;
}
