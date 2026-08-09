package com.platform.name.Buisness.Order;

import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderItem;
import com.platform.name.Domain.Order.OrderShipment;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentEntity;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;

import java.util.List;

public class OrderConverter {
    private OrderConverter() {}

    public static Order converToOrder(OrderEntity entity) {
        List<OrderItem> items = entity.getItems() == null
                ? List.of()
                : entity.getItems().stream().map(OrderConverter::convertItemToDomain).toList();
        return base(entity).items(items).build();
    }

    public static Order convertToOrderSummary(OrderEntity entity) {
        return base(entity).items(List.of()).build();
    }

    private static Order.OrderBuilder base(OrderEntity entity) {
        return Order.builder()
                .id(entity.getId())
                .merchantId(entity.getMerchantId())
                .customerId(entity.getCustomerId())
                .customerName(entity.getCustomerName())
                .customerEmail(entity.getCustomerEmail())
                .customerPhone(entity.getCustomerPhone())
                .shippingProvider(entity.getShippingProvider())
                .shippingServiceId(entity.getShippingServiceId())
                .shippingPaymentBy(entity.getShippingPaymentBy())
                .shippingCurrency(entity.getShippingCurrency())
                .shippingQuotedAt(entity.getShippingQuotedAt())
                .destinationBranchId(entity.getDestinationBranchId())
                .destinationCountryCode(entity.getDestinationCountryCode())
                .destinationCity(entity.getDestinationCity())
                .destinationArea(entity.getDestinationArea())
                .destinationAddress(entity.getDestinationAddress())
                .destinationGoogleMapsUrl(entity.getDestinationGoogleMapsUrl())
                .destinationLatitude(entity.getDestinationLatitude())
                .destinationLongitude(entity.getDestinationLongitude())
                .notes(entity.getNotes())
                .orderStatus(entity.getOrderStatus())
                .paymentMethod(entity.getPaymentMethod())
                .paymentStatus(entity.getPaymentStatus())
                .subtotal(entity.getSubtotal())
                .providerShippingAmount(entity.getProviderShippingAmount())
                .shippingAmount(entity.getShippingAmount())
                .totalAmount(entity.getTotalAmount())
                .amountDueNow(entity.getAmountDueNow())
                .cashDueOnDelivery(entity.getCashDueOnDelivery())
                .darbAssabilShipment(convertShipment(entity.getDarbAssabilShipment()))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .paidAt(entity.getPaidAt())
                .paymentProofAvailable(entity.isPaymentProofAvailable())
                .paymentProofFileName(entity.getPaymentProofFileName())
                .paymentProofContentType(entity.getPaymentProofContentType())
                .paymentProofFileSize(entity.getPaymentProofFileSize())
                .paymentProofUploadedAt(entity.getPaymentProofUploadedAt())
                .paymentProofReviewedAt(entity.getPaymentProofReviewedAt());
    }

    private static OrderItem convertItemToDomain(OrderItemEntity entity) {
        return OrderItem.builder()
                .id(entity.getId())
                .productId(entity.getProductId())
                .productName(entity.getProductName())
                .colorName(entity.getColorName())
                .colorHex(entity.getColorHex())
                .colorSku(entity.getColorSku())
                .colorImageUrl(entity.getColorImageUrl())
                .quantity(entity.getQuantity())
                .unitPrice(entity.getUnitPrice())
                .unitCost(entity.getUnitCost())
                .lineTotal(entity.getLineTotal())
                .productType(entity.getProductType())
                .digitalInstructions(entity.getDigitalInstructions())
                .widthCM(entity.getWidthCM())
                .heightCM(entity.getHeightCM())
                .lengthCM(entity.getLengthCM())
                .fragile(entity.isFragile())
                .allowInspection(entity.isAllowInspection())
                .allowTesting(entity.isAllowTesting())
                .build();
    }

    private static OrderShipment convertShipment(DarbAssabilShipmentEntity entity) {
        if (entity == null) return null;
        return OrderShipment.builder()
                .provider("DARB_ASSABIL")
                .status(entity.getStatus())
                .remoteShipmentId(entity.getRemoteShipmentId())
                .remoteReference(entity.getRemoteReference())
                .remoteStatus(entity.getRemoteStatus())
                .attemptCount(entity.getAttemptCount())
                .lastErrorCode(entity.getLastErrorCode())
                .lastErrorMessage(entity.getLastErrorMessage())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
