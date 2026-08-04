package com.platform.name.Persistence.Entity.Order;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Entity
@Table(name="order_items")
public class OrderItemEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "Id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private OrderEntity order;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "unit_cost", precision = 19, scale = 2)
    private BigDecimal unitCost;

    @Column(name = "line_total", nullable = false, precision = 19, scale = 2)
    private BigDecimal lineTotal;

    @Column(name = "width_cm", nullable = false, precision = 19, scale = 2)
    private BigDecimal widthCM;

    @Column(name = "height_cm", nullable = false, precision = 19, scale = 2)
    private BigDecimal heightCM;

    @Column(name = "length_cm", nullable = false, precision = 19, scale = 2)
    private BigDecimal lengthCM;

    @Column(name = "fragile", nullable = false)
    private boolean fragile;

    @Column(name = "allow_inspection", nullable = false)
    private boolean allowInspection;

    @Column(name = "allow_testing", nullable = false)
    private boolean allowTesting;
}
