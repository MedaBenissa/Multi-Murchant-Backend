package com.platform.name.Domain.Customer.CustomerRR;

import com.platform.name.Domain.Customer.Customer;

import org.springframework.data.domain.Page;

import java.util.List;

public record CustomerPageResponse(
        List<Customer> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        boolean hasNext,
        boolean hasPrevious
) {
    public static CustomerPageResponse from(
            Page<Customer> customers
    ) {
        return new CustomerPageResponse(
                customers.getContent(),
                customers.getNumber(),
                customers.getSize(),
                customers.getTotalElements(),
                customers.getTotalPages(),
                customers.isFirst(),
                customers.isLast(),
                customers.hasNext(),
                customers.hasPrevious()
        );
    }
}