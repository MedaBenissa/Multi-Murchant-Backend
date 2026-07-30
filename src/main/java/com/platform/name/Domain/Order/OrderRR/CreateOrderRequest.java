package com.platform.name.Domain.Order.OrderRR;


import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class CreateOrderRequest {
    private String customerName;
    private String customerEmail;
    private String customerPhone;
    private List<CreateOrderItemRequest> items;
}
