package com.platform.name.Domain.Product;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@AllArgsConstructor
@Builder
public class Product {
    private Long id;
    private Long merchantId;
    private ProductCategory category;
    private String name;
    private String slug;
    private String description;
    private BigDecimal price;
    private BigDecimal unitCost;
    private Integer stockQuantity;
    private ProductType productType;
    private DigitalDeliveryType digitalDeliveryType;
    private String digitalInstructions;
    private long digitalAvailableCodeCount;
    private long digitalReservedCodeCount;
    private long digitalDeliveredCodeCount;
    private long digitalRevokedCodeCount;
    private BigDecimal widthCM;
    private BigDecimal heightCM;
    private BigDecimal lengthCM;
    private boolean fragile;
    private boolean allowInspection;
    private boolean allowTesting;
    private ProductStatus productStatus;
    private boolean featured;
    private List<String> images;
    private List<ProductColor> colors;
    private Instant createdAt;
    private Instant updatedAt;
}
