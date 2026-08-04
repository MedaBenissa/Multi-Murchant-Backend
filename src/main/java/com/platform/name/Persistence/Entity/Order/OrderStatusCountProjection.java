package com.platform.name.Persistence.Entity.Order;

import com.platform.name.Domain.Order.OrderStatus;

public interface OrderStatusCountProjection {
    OrderStatus getStatus();
    Long getCount();
}
