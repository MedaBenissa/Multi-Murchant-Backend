package com.platform.name.Domain.Customer;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
@AllArgsConstructor
public class Customer {
    private Long id;
    private Long merchantId;
    private String name;
    private String email;
    private String phone;
    private String notes;
    private long orderCount;
    private Instant createdAt;
    private Instant updateAt;
}
