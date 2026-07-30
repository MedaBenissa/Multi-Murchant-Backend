package com.platform.name.Buisness.Order;

import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderItem;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;

import java.util.List;

public class OrderConverter {
    public OrderConverter () {}

    public static Order converToOrder(OrderEntity orderEntity) {
        List<OrderItem> items =
                orderEntity.getItems() == null
                        ? List.of()
                        : orderEntity
                        .getItems()
                        .stream()
                        .map(OrderConverter::convertItemToDomain)
                        .toList();

        return Order.builder()
                .id(orderEntity.getId())
                .merchantId(orderEntity.getMerchantId())
                .customerName(orderEntity.getCustomerName())
                .customerEmail(orderEntity.getCustomerEmail())
                .customerPhone(orderEntity.getCustomerPhone())
                .orderStatus(orderEntity.getOrderStatus())
                .paymentStatus(orderEntity.getPaymentStatus())
                .subtotal(orderEntity.getSubtotal())
                .shippingAmount(orderEntity.getShippingAmount())
                .totalAmount(orderEntity.getTotalAmount())
                .items(items)
                .createdAt(orderEntity.getCreatedAt())
                .updatedAt(orderEntity.getUpdatedAt())
                .paidAt(orderEntity.getPaidAt())
                .build();
    }

    public static Order convertToOrderSummary(OrderEntity orderEntity) {
        return Order.builder()
                .id(orderEntity.getId())
                .merchantId(orderEntity.getMerchantId())
                .customerName(orderEntity.getCustomerName())
                .customerEmail(orderEntity.getCustomerEmail())
                .customerPhone(orderEntity.getCustomerPhone())
                .orderStatus(orderEntity.getOrderStatus())
                .paymentStatus(orderEntity.getPaymentStatus())
                .subtotal(orderEntity.getSubtotal())
                .shippingAmount(orderEntity.getShippingAmount())
                .totalAmount(orderEntity.getTotalAmount())
                .items(List.of())
                .createdAt(orderEntity.getCreatedAt())
                .updatedAt(orderEntity.getUpdatedAt())
                .paidAt(orderEntity.getPaidAt())
                .build();
    }

    private static OrderItem convertItemToDomain(
            OrderItemEntity entity
    ) {
        return OrderItem.builder()
                .id(entity.getId())
                .productId(entity.getProductId())
                .productName(entity.getProductName())
                .quantity(entity.getQuantity())
                .unitPrice(entity.getUnitPrice())
                .unitCost(entity.getUnitCost())
                .lineTotal(entity.getLineTotal())
                .build();
    }
}
