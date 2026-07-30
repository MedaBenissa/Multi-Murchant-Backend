package com.platform.name.Domain.Product.ProductRR;


import com.platform.name.Domain.Product.ProductStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@Builder
public class UpdateProductRequest {
    private String name;
    private String description;
    private BigDecimal price;
    private BigDecimal unitCost;
    private Integer stockQuantity;
    private ProductStatus productStatus;
}
