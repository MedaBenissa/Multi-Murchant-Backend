package com.platform.name.Persistence.Entity.Order;

import com.platform.name.Domain.Order.PaymentStatus;

public interface PaymentStatusCountProjection {
    PaymentStatus getStatus();
    Long getCount();
}
