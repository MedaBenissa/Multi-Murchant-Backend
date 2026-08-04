package com.platform.name.Domain.Order;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@Builder
public class OrderItem {
    private Long id;
    private Long productId;
    private String productName;
    private int quantity;
    private BigDecimal unitPrice;
    private BigDecimal unitCost;
    private BigDecimal lineTotal;
    private BigDecimal widthCM;
    private BigDecimal heightCM;
    private BigDecimal lengthCM;
    private boolean fragile;
    private boolean allowInspection;
    private boolean allowTesting;
}
