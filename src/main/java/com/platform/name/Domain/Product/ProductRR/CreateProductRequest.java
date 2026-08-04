package com.platform.name.Domain.Product.ProductRR;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@AllArgsConstructor
public class CreateProductRequest {
    private String name;
    private String description;
    private BigDecimal price;
    private BigDecimal unitCost;
    private int stockQuantity;
    private BigDecimal widthCM;
    private BigDecimal heightCM;
    private BigDecimal lengthCM;
    private Boolean fragile;
    private Boolean allowInspection;
    private Boolean allowTesting;
    private List<String> images;
    private Boolean featured;
}

