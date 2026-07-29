package com.platform.name.Domain.Merchant;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@AllArgsConstructor
@Builder
public class Merchant {
    private Long id;
    private String name;
    private String slug;
    private String description;
    private MerchantCategory category;
    private String country;
    private String currencyCode;
    private String contactEmail;
    private String contactPhone;
    private MerchantStatus status;
    private Instant createdAt;
    private Instant updatedAt;
}

