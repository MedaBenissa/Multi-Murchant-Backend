package com.platform.name.Buisness.ProductService;

import com.platform.name.Domain.Product.Product;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Persistence.Entity.Product.ProductEntity;

import java.util.ArrayList;
import java.util.List;

public class ProductConverter {

    private ProductConverter() {}

    public static Product convertToProduct(ProductEntity productEntity){
        return Product.builder()
                .id(productEntity.getId())
                .merchantId(productEntity.getMerchantId())
                .name(productEntity.getName())
                .slug(productEntity.getSlug())
                .description(productEntity.getDescription())
                .price(productEntity.getPrice())
                .unitCost(productEntity.getUnitCost())
                .stockQuantity(productEntity.getStockQuantity())
                .widthCM(productEntity.getWidthCM())
                .heightCM(productEntity.getHeightCM())
                .lengthCM(productEntity.getLengthCM())
                .fragile(productEntity.isFragile())
                .allowInspection(productEntity.isAllowInspection())
                .allowTesting(productEntity.isAllowTesting())
                .productStatus(productEntity.getProductStatus())
                .featured(productEntity.isFeatured())
                .images(productEntity.getImages() == null ? List.of() : new ArrayList<>(productEntity.getImages()))
                .createdAt(productEntity.getCreatedAt())
                .updatedAt(productEntity.getUpdatedAt())
                .build();
    }
}