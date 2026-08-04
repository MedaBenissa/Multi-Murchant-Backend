package com.platform.name.Persistence.Entity.Order;


import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentEntity;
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

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "customerName", nullable = false)
    private String customerName;

    @Column(name = "customerEmail", nullable = false)
    private String customerEmail;

    @Column(name = "customerPhone", nullable = false)
    private String customerPhone;

    @Column(name = "shipping_provider", length = 40)
    private String shippingProvider;

    @Column(name = "shipping_service_id", length = 255)
    private String shippingServiceId;

    @Column(name = "shipping_payment_by", length = 20)
    private String shippingPaymentBy;

    @Column(name = "shipping_currency", length = 10)
    private String shippingCurrency;

    @Column(name = "shipping_quoted_at")
    private Instant shippingQuotedAt;

    @Column(name = "destination_branch_id", length = 255)
    private String destinationBranchId;

    @Column(name = "destination_country_code", length = 3)
    private String destinationCountryCode;

    @Column(name = "destination_city", length = 100)
    private String destinationCity;

    @Column(name = "destination_area", length = 100)
    private String destinationArea;

    @Column(name = "destination_address", length = 500)
    private String destinationAddress;

    @Column(name = "destination_latitude", precision = 10, scale = 7)
    private BigDecimal destinationLatitude;

    @Column(name = "destination_longitude", precision = 10, scale = 7)
    private BigDecimal destinationLongitude;

    @Column(length = 2000)
    private String notes;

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

    /** Amount returned by Darb, even when the merchant pays it. */
    @Column(name = "provider_shipping_amount", nullable = false)
    private BigDecimal providerShippingAmount;

    /** Amount charged to the storefront customer. */
    @Column(name = "shipping_amount", nullable = false)
    private BigDecimal shippingAmount;

    @Column(name = "total_amount", nullable = false)
    private BigDecimal totalAmount;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<OrderItemEntity> items = new ArrayList<>();

    @OneToOne(mappedBy = "order", fetch = FetchType.LAZY)
    private DarbAssabilShipmentEntity darbAssabilShipment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    public void addItem(OrderItemEntity item) {
        items.add(item);
        item.setOrder(this);
    }

    @PrePersist
    protected void beforeInsert() {
        Instant now = Instant.now();
        if (orderStatus == null) orderStatus = OrderStatus.Pending;
        if (paymentStatus == null) paymentStatus = PaymentStatus.Pending;
        if (subtotal == null) subtotal = BigDecimal.ZERO;
        if (providerShippingAmount == null) providerShippingAmount = BigDecimal.ZERO;
        if (shippingAmount == null) shippingAmount = BigDecimal.ZERO;
        if (totalAmount == null) totalAmount = BigDecimal.ZERO;
        if (items == null) items = new ArrayList<>();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void beforeUpdate() {
        updatedAt = Instant.now();
    }
}
