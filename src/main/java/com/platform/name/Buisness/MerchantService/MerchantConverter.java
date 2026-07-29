package com.platform.name.Buisness.MerchantService;

import com.platform.name.Domain.Merchant.Merchant;
import com.platform.name.Domain.Merchant.MerchantCategory;
import com.platform.name.Domain.Merchant.MerchantStatus;
import com.platform.name.Persistence.Entity.Merchant.MerchantEntity;

public class MerchantConverter {

    private MerchantConverter() {}

    public static Merchant convertToMerchant(MerchantEntity merchantEntity) {
        return Merchant.builder()
                .id(merchantEntity.getId())
                .name(merchantEntity.getName())
                .slug(merchantEntity.getSlug())
                .description(merchantEntity.getDescription())
                .category(merchantEntity.getCategory())
                .country(merchantEntity.getCountry())
                .currencyCode(merchantEntity.getCurrencyCode())
                .contactEmail(merchantEntity.getContactEmail())
                .contactPhone(merchantEntity.getContactPhone())
                .status(merchantEntity.getStatus())
                .createdAt(merchantEntity.getCreatedAt())
                .updatedAt(merchantEntity.getUpdatedAt())
                .build();
    }
}