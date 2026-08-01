package com.platform.name.Domain.Customer.CustomerRR;

public record CreateCustomerRequest(
        String name,
        String email,
        String phone,
        String notes
) {
}
