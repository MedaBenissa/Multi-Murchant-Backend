package com.platform.name.Persistence.Entity.Order;

import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentMethod;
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

    // A phone number is mandatory for shipments, but not for a digital-only
    // checkout where email is the secure delivery channel.
    @Column(name = "customerPhone")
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

    @Column(name = "destination_google_maps_url", length = 2048)
    private String destinationGoogleMapsUrl;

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
    @Column(name = "payment_method", nullable = false, length = 30)
    @Builder.Default
    private PaymentMethod paymentMethod = PaymentMethod.Cash;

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

    /** Amount paid before delivery through bank transfer or Ezone Pay. */
    @Column(name = "amount_due_now", nullable = false)
    private BigDecimal amountDueNow;

    /** Amount that the delivery courier must collect in cash. */
    @Column(name = "cash_due_on_delivery", nullable = false)
    private BigDecimal cashDueOnDelivery;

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

    @Column(name = "public_access_token_hash", length = 64, unique = true)
    private String publicAccessTokenHash;

    @Column(name = "public_access_token_expires_at")
    private Instant publicAccessTokenExpiresAt;

    /** Client-supplied idempotency key for a public checkout attempt. */
    @Column(name = "checkout_idempotency_key", length = 80)
    private String checkoutIdempotencyKey;

    @Column(name = "checkout_request_fingerprint", length = 64)
    private String checkoutRequestFingerprint;

    @Column(name = "digital_delivery_access_token_hash", length = 64, unique = true)
    private String digitalDeliveryAccessTokenHash;

    @Column(name = "digital_delivery_access_token_expires_at")
    private Instant digitalDeliveryAccessTokenExpiresAt;

    @Transient
    private boolean paymentProofAvailable;

    @Transient
    private String paymentProofFileName;

    @Transient
    private String paymentProofContentType;

    @Transient
    private Long paymentProofFileSize;

    @Transient
    private Instant paymentProofUploadedAt;

    @Transient
    private Instant paymentProofReviewedAt;

    public void addItem(OrderItemEntity item) {
        items.add(item);
        item.setOrder(this);
    }

    @PrePersist
    protected void beforeInsert() {
        Instant now = Instant.now();
        if (orderStatus == null) orderStatus = OrderStatus.Pending;
        if (paymentMethod == null) paymentMethod = PaymentMethod.Cash;
        if (paymentStatus == null) paymentStatus = PaymentStatus.Pending;
        if (subtotal == null) subtotal = BigDecimal.ZERO;
        if (providerShippingAmount == null) providerShippingAmount = BigDecimal.ZERO;
        if (shippingAmount == null) shippingAmount = BigDecimal.ZERO;
        if (totalAmount == null) totalAmount = BigDecimal.ZERO;
        if (amountDueNow == null) amountDueNow = BigDecimal.ZERO;
        if (cashDueOnDelivery == null) cashDueOnDelivery = BigDecimal.ZERO;
        if (items == null) items = new ArrayList<>();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void beforeUpdate() {
        updatedAt = Instant.now();
    }
}
