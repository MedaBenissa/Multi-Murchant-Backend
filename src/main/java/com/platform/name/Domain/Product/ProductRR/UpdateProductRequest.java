package com.platform.name.Domain.Product.ProductRR;


import com.platform.name.Domain.Product.ProductStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@AllArgsConstructor
@Builder
public class UpdateProductRequest {
    private String name;
    private String description;
    private BigDecimal price;
    private BigDecimal unitCost;
    private Integer stockQuantity;
    private BigDecimal widthCM;
    private BigDecimal heightCM;
    private BigDecimal lengthCM;
    private Boolean fragile;
    private Boolean allowInspection;
    private Boolean allowTesting;
    private ProductStatus productStatus;
    private List<String> images;
    private Boolean featured;
}

