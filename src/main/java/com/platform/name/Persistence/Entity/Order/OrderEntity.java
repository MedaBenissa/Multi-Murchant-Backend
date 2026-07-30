package com.platform.name.Persistence.Entity.Order;


import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Entity
@Table(name="orders")
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "Id")
    private Long id;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "customerName", nullable = false)
    private String customerName;

    @Column(name = "customerEmail", nullable = false)
    private String customerEmail;

    @Column(name = "customerPhone", nullable = false)
    private String customerPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_status", nullable = false)
    @Builder.Default
    private OrderStatus orderStatus = OrderStatus.Pending;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false)
    @Builder.Default
    private PaymentStatus paymentStatus = PaymentStatus.Pending;

    @Column(name = "subtotal", nullable = false)
    private BigDecimal subtotal;

    @Column(name = "shipping_amount", nullable = false)
    private BigDecimal shippingAmount;

    @Column(name = "total_amount", nullable = false)
    private BigDecimal totalAmount;

    @OneToMany(
            mappedBy = "order",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    @Builder.Default
    private List<OrderItemEntity> items = new ArrayList<>();

    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    @Column(
            name = "updated_at",
            nullable = false
    )
    private Instant updatedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    public void addItem(
            OrderItemEntity item
    ) {
        items.add(item);
        item.setOrder(this);
    }

    @PrePersist
    protected void beforeInsert() {
        Instant now = Instant.now();

        if (orderStatus == null) {
            orderStatus =
                    OrderStatus.Pending;
        }

        if (paymentStatus == null) {
            paymentStatus =
                    PaymentStatus.Pending;
        }

        if (subtotal == null) {
            subtotal =
                    BigDecimal.ZERO;
        }

        if (shippingAmount == null) {
            shippingAmount =
                    BigDecimal.ZERO;
        }

        if (totalAmount == null) {
            totalAmount =
                    BigDecimal.ZERO;
        }

        if (items == null) {
            items =
                    new ArrayList<>();
        }

        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void beforeUpdate() {
        updatedAt = Instant.now();
    }
}
