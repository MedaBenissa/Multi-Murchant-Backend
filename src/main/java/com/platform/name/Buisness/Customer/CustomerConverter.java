package com.platform.name.Buisness.Customer;

import com.platform.name.Domain.Customer.Customer;
import com.platform.name.Persistence.Entity.Customer.CustomerEntity;

public final class CustomerConverter {

    private CustomerConverter() {
    }

    public static Customer convertToCustomer(CustomerEntity entity) {
        return Customer.builder()
                .id(entity.getId())
                .merchantId(entity.getMerchantId())
                .name(entity.getName())
                .email(entity.getEmail())
                .phone(entity.getPhone())
                .notes(entity.getNotes())
                .orderCount(entity.getOrderCount())
                .createdAt(entity.getCreatedAt())
                .updateAt(entity.getUpdatedAt())
                .build();
    }
}





