package com.platform.name.Domain.Customer.CustomerRR;

public record UpdateCustomerRequest(
        String name,
        String email,
        String phone,
        String notes
) {
}
