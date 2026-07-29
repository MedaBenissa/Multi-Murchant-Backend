package com.platform.name.Domain.Merchant.MerchantRR;

import com.platform.name.Domain.Merchant.MerchantCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;


@Data
@Builder
@AllArgsConstructor
public class CreateMerchantRequest {
    private String name;
    private String description;
    private MerchantCategory category;
    private String country;
    private String currencyCode;
    private String contactEmail;
    private String contactPhone;
}
