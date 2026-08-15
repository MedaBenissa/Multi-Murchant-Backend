package com.platform.name.Buisness.ProductService;

import com.platform.name.Buisness.ProductService.Digital.DigitalProductInventoryService;
import com.platform.name.Domain.Product.Product;
import com.platform.name.Domain.Product.ProductCategory;
import com.platform.name.Domain.Product.ProductColor;
import com.platform.name.Persistence.Entity.Product.ProductEntity;

import java.util.ArrayList;
import java.util.List;

public class ProductConverter {

    private ProductConverter() {}

    public static Product convertToProduct(ProductEntity productEntity) {
        return convertToProduct(productEntity, new DigitalProductInventoryService.InventorySummary(0, 0, 0, 0));
    }

    public static Product convertToProduct(
            ProductEntity productEntity,
            DigitalProductInventoryService.InventorySummary inventory
    ) {
        DigitalProductInventoryService.InventorySummary safeInventory = inventory == null
                ? new DigitalProductInventoryService.InventorySummary(0, 0, 0, 0)
                : inventory;
        return Product.builder()
                .id(productEntity.getId())
                .merchantId(productEntity.getMerchantId())
                .category(productEntity.getCategory() == null ? null : new ProductCategory(
                        productEntity.getCategory().getId(),
                        productEntity.getCategory().getName()
                ))
                .name(productEntity.getName())
                .slug(productEntity.getSlug())
                .description(productEntity.getDescription())
                .price(productEntity.getPrice())
                .unitCost(productEntity.getUnitCost())
                .stockQuantity(productEntity.getStockQuantity())
                .productType(productEntity.getProductType())
                .digitalDeliveryType(productEntity.getDigitalDeliveryType())
                .digitalInstructions(productEntity.getDigitalInstructions())
                .digitalAvailableCodeCount(safeInventory.available())
                .digitalReservedCodeCount(safeInventory.reserved())
                .digitalDeliveredCodeCount(safeInventory.delivered())
                .digitalRevokedCodeCount(safeInventory.revoked())
                .widthCM(productEntity.getWidthCM())
                .heightCM(productEntity.getHeightCM())
                .lengthCM(productEntity.getLengthCM())
                .fragile(productEntity.isFragile())
                .allowInspection(productEntity.isAllowInspection())
                .allowTesting(productEntity.isAllowTesting())
                .productStatus(productEntity.getProductStatus())
                .featured(productEntity.isFeatured())
                .images(productEntity.getImages() == null ? List.of() : new ArrayList<>(productEntity.getImages()))
                .colors(productEntity.getColors() == null ? List.of() : productEntity.getColors().stream()
                        .map(color -> new ProductColor(
                                color.getName(),
                                color.getHex(),
                                color.getSku(),
                                color.getImageUrls() == null ? List.of() : new ArrayList<>(color.getImageUrls()),
                                color.getPrice(),
                                color.getUnitCost(),
                                color.getStockQuantity()
                        )).toList())
                .createdAt(productEntity.getCreatedAt())
                .updatedAt(productEntity.getUpdatedAt())
                .build();
    }
}
