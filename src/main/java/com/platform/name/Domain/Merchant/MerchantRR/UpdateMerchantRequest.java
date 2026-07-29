package com.platform.name.Domain.Merchant.MerchantRR;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

@Data
@AllArgsConstructor
@Builder
public class UpdateMerchantRequest {
    private String description;
    private String contactEmail;
    private String contactPhone;
}
