package com.platform.name.Domain.Order.OrderRR;

import com.platform.name.Domain.Order.OrderStatus;

public record UpdateOrderStatusRequest(
        OrderStatus orderStatus
) {
}
