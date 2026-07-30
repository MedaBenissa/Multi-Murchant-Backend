package com.platform.name.Domain.Order;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@AllArgsConstructor
@Builder
public class Order {
    private Long id;
    private Long merchantId;
    private String customerName;
    private String customerEmail;
    private String customerPhone;
    private OrderStatus orderStatus = OrderStatus.Pending;
    private PaymentStatus paymentStatus = PaymentStatus.Pending;
    private BigDecimal subtotal;
    private BigDecimal shippingAmount;
    private BigDecimal totalAmount;
    private List<OrderItem> items = new ArrayList<>();
    private Instant createdAt;
    private Instant updatedAt;
    private Instant paidAt;
}
