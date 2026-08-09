package com.platform.name.Buisness.ProductService.Digital;

import com.platform.name.Buisness.Notification.MerchantNotificationService;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DigitalOrderFulfillmentService {
    private final DigitalProductInventoryService digitalInventoryService;
    private final MerchantNotificationService notificationService;

    public void fulfillPaidOrder(OrderEntity order) {
        if (order == null || order.getPaymentStatus() != PaymentStatus.Paid) {
            return;
        }

        boolean hasDigitalItems = order.getItems() != null
                && order.getItems().stream()
                        .anyMatch(item -> item.getProductType() == ProductType.Digital);
        if (!hasDigitalItems) {
            return;
        }

        digitalInventoryService.deliverForPaidOrder(order);

        if (!isDigitalOnly(order)
                || order.getOrderStatus() == OrderStatus.Cancelled
                || order.getOrderStatus() == OrderStatus.Completed) {
            return;
        }

        order.setOrderStatus(OrderStatus.Completed);
        notificationService.orderStatusChanged(order, OrderStatus.Completed);
    }

    public boolean isDigitalOnly(OrderEntity order) {
        return order != null
                && order.getItems() != null
                && !order.getItems().isEmpty()
                && order.getItems().stream()
                        .allMatch(item -> item.getProductType() == ProductType.Digital);
    }
}
