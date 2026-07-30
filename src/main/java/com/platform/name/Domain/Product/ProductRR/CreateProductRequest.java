package com.platform.name.Domain.Product.ProductRR;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
@AllArgsConstructor
public class CreateProductRequest {
    private String name;
    private String description;
    private BigDecimal price;
    private BigDecimal unitCost;
    private int stockQuantity;
}

