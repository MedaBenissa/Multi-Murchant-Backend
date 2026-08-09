package com.platform.name.Domain.Order;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@AllArgsConstructor
@Builder
public class Order {
    private Long id;
    private Long merchantId;
    private Long customerId;
    private String customerName;
    private String customerEmail;
    private String customerPhone;
    private String shippingProvider;
    private String shippingServiceId;
    private String shippingPaymentBy;
    private String shippingCurrency;
    private Instant shippingQuotedAt;
    private String destinationBranchId;
    private String destinationCountryCode;
    private String destinationCity;
    private String destinationArea;
    private String destinationAddress;
    private String destinationGoogleMapsUrl;
    private BigDecimal destinationLatitude;
    private BigDecimal destinationLongitude;
    private String notes;
    private OrderStatus orderStatus;
    private PaymentMethod paymentMethod;
    private PaymentStatus paymentStatus;
    private BigDecimal subtotal;
    private BigDecimal providerShippingAmount;
    private BigDecimal shippingAmount;
    private BigDecimal totalAmount;
    private BigDecimal amountDueNow;
    private BigDecimal cashDueOnDelivery;
    private List<OrderItem> items;
    private OrderShipment darbAssabilShipment;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant paidAt;
    private boolean paymentProofAvailable;
    private String paymentProofFileName;
    private String paymentProofContentType;
    private Long paymentProofFileSize;
    private Instant paymentProofUploadedAt;
    private Instant paymentProofReviewedAt;
}
