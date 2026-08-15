package com.platform.name.Buisness.Store;

import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Domain.Product.ProductColor;
import com.platform.name.Domain.Store.StorefrontRR.StorefrontProductResponse;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class StorefrontProductReader {
    private static final String DEFAULT_CURRENCY = "LYD";

    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public List<StorefrontProductResponse> findActiveProducts(Long merchantId) {
        return productRepository.findAllByMerchantIdAndProductStatusOrderByCreatedAtDesc(merchantId, ProductStatus.Active)
                .stream()
                .map(this::toStorefrontProduct)
                .toList();
    }

    private StorefrontProductResponse toStorefrontProduct(ProductEntity product) {
        List<String> images = product.getImages() == null ? List.of() : List.copyOf(product.getImages());

        int stockQuantity = product.getStockQuantity() == null ? 0 : product.getStockQuantity();

        return new StorefrontProductResponse(
                product.getId(),
                product.getSlug(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                DEFAULT_CURRENCY,
                images,
                product.getProductStatus().name(),
                stockQuantity,
                stockQuantity > 0,
                product.isFeatured(),
                product.getProductType(),
                product.getDigitalInstructions(),
                product.getCategory() == null ? null : product.getCategory().getName(),
                product.getColors() == null ? List.of() : product.getColors().stream()
                        .map(color -> new ProductColor(
                                color.getName(),
                                color.getHex(),
                                color.getSku(),
                                color.getImageUrls() == null ? List.of() : List.copyOf(color.getImageUrls()),
                                color.getPrice(),
                                color.getUnitCost(),
                                color.getStockQuantity()
                        )).toList()
        );
    }
}
