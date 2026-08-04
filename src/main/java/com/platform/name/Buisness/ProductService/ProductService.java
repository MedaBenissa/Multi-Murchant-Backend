package com.platform.name.Buisness.ProductService;


import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Product.ProductNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Domain.Product.Product;
import com.platform.name.Domain.Product.ProductRR.CreateProductRequest;
import com.platform.name.Domain.Product.ProductRR.PaginationResponse;
import com.platform.name.Domain.Product.ProductRR.UpdateProductRequest;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipEntity;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ProductService {
    private static final BigDecimal DEFAULT_DIMENSION_CM = new BigDecimal("10.00");

    private final ProductRepository productRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;

    @Transactional
    public PaginationResponse<Product> getAllProducts(
            Long merchantId,
            String authProviderId,
            int page,
            int size
    ) {
        UserEntity userEntity = userRepository.findByAuthProviderId(authProviderId).orElseThrow(() -> new UserNotFoundException("User Not Found"));


        Optional<MembershipEntity> membershipEntity = Optional.of(membershipRepository.findByUserIdAndMerchantIdAndStatus(userEntity.getId(), merchantId, MembershipStatus.Active)
                .orElseThrow(() -> new MerchantAccessDeniedException("You do not have access to this Merchant")));

        validatePagination(page, size);

        Pageable pageable =
                PageRequest.of(page, size,
                        Sort.by(
                                Sort.Direction.DESC,
                                "createdAt"
                        )
                );

        Page<ProductEntity> productPage = productRepository.findAllByMerchantId(merchantId, pageable);

        List<Product> products = productPage.getContent().stream()
                .map(ProductConverter::convertToProduct)
                .toList();

        return PaginationResponse.<Product>builder().content(products)
                .page(productPage.getNumber())
                .size(productPage.getSize())
                .totalElements(productPage.getTotalElements())
                .totalPages(productPage.getTotalPages())
                .first(productPage.isFirst())
                .last(productPage.isLast())
                .hasNext(productPage.hasNext())
                .hasPrevious(productPage.hasPrevious())
                .build();
    }


    @Transactional
    public Product createProduct(Long merchantId, CreateProductRequest request, String authProviderId) {
        UserEntity userEntity = userRepository.findByAuthProviderId(authProviderId).orElseThrow(() -> new UserNotFoundException("User Not Found"));

        Optional<MembershipEntity> membershipEntity = Optional.of(membershipRepository.findByUserIdAndMerchantIdAndStatus(userEntity.getId(), merchantId, MembershipStatus.Active).orElseThrow(() ->
                new MerchantAccessDeniedException(
                        "You do not have access to this merchant"
                )
        ));;

        ensureCanManageProducts(membershipEntity.get());

        String normalizedName = requireString(request.getName(), "Product name is required");

        String normalizedDescription = requireString(request.getDescription(), "Product description is required");

        validatePrice(request.getPrice());

        validateStockQuantity(request.getStockQuantity());

        BigDecimal widthCM = normalizeDimension(request.getWidthCM(), "Product width");
        BigDecimal heightCM = normalizeDimension(request.getHeightCM(), "Product height");
        BigDecimal lengthCM = normalizeDimension(request.getLengthCM(), "Product length");

        List<String> normalizedImages = normalizeImages(request.getImages());

        String generatedSlug = generateUniqueSlug(merchantId, normalizedName);

        ProductEntity product = ProductEntity.builder()
                .merchantId(merchantId)
                .name(normalizedName)
                .slug(generatedSlug)
                .description(normalizedDescription)
                .price(request.getPrice())
                .unitCost(request.getUnitCost())
                .stockQuantity(request.getStockQuantity())
                .widthCM(widthCM)
                .heightCM(heightCM)
                .lengthCM(lengthCM)
                .fragile(Boolean.TRUE.equals(request.getFragile()))
                .allowInspection(Boolean.TRUE.equals(request.getAllowInspection()))
                .allowTesting(Boolean.TRUE.equals(request.getAllowTesting()))
                .productStatus(ProductStatus.Draft)
                .featured(Boolean.TRUE.equals(request.getFeatured()))
                .images(normalizedImages)
                .build();

        ProductEntity savedProduct = productRepository.save(product);

        return ProductConverter.convertToProduct(savedProduct);

    }

    @Transactional(readOnly = true)
    public Product getProduct(Long merchantId, Long productId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId).orElseThrow(() -> new UserNotFoundException("User Not Found"));

        boolean hasAccess = membershipRepository.existsByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active);

        if (!hasAccess) {
            throw new MerchantAccessDeniedException("You do not have access to this merchant");
        }

        Optional<ProductEntity> product = Optional.of(productRepository.findByIdAndMerchantId(productId, merchantId).orElseThrow(() ->
                new ProductNotFoundException(
                        "Product not found"
                )
        ));;

        return ProductConverter.convertToProduct(product.get());
    }

    @Transactional
    public Product updateProduct(Long merchantId, Long productId, UpdateProductRequest request, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId).orElseThrow(() -> new UserNotFoundException("User Not Found"));

        Optional<MembershipEntity> membershipEntity = Optional.of(membershipRepository.findByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active).orElseThrow(() ->
                new MerchantAccessDeniedException(
                        "You do not have access to this merchant"
                )
        ));

        ensureCanManageProducts(
                membershipEntity.get()
        );

        Optional<ProductEntity> product = Optional.of(productRepository.findByIdAndMerchantId(productId, merchantId).orElseThrow(() ->
                new ProductNotFoundException(
                        "Product not found"
                )
        ));;

        if (request.getName() != null) {
            product.get().setName(
                    requireString(
                            request.getName(),
                            "Product name cannot be empty"
                    )
            );
        }

        if (request.getDescription() != null) {
            product.get().setDescription(
                    requireString(
                            request.getDescription(),
                            "Product description cannot be empty"
                    )
            );
        }

        if (request.getPrice() != null) {
            validatePrice(
                    request.getPrice()
            );

            product.get().setPrice(
                    request.getPrice()
            );
        }

        if (request.getUnitCost() != null) {
            product.get().setUnitCost(
                    request.getUnitCost()
            );
        }

        if (request.getStockQuantity() != null) {
            validateStockQuantity(request.getStockQuantity());

            product.get().setStockQuantity(request.getStockQuantity());
        }

        if (request.getWidthCM() != null) {
            product.get().setWidthCM(normalizeDimension(request.getWidthCM(), "Product width"));
        }

        if (request.getHeightCM() != null) {
            product.get().setHeightCM(normalizeDimension(request.getHeightCM(), "Product height"));
        }

        if (request.getLengthCM() != null) {
            product.get().setLengthCM(normalizeDimension(request.getLengthCM(), "Product length"));
        }

        if (request.getFragile() != null) {
            product.get().setFragile(request.getFragile());
        }

        if (request.getAllowInspection() != null) {
            product.get().setAllowInspection(request.getAllowInspection());
        }

        if (request.getAllowTesting() != null) {
            product.get().setAllowTesting(request.getAllowTesting());
        }

        if (request.getProductStatus() != null) {
            product.get().setProductStatus(request.getProductStatus());
        }

        if (request.getFeatured() != null) {
            product.get().setFeatured(request.getFeatured());
        }

        if (request.getImages() != null) {
            product.get().setImages(normalizeImages(request.getImages()));
        }

        ProductEntity updatedProduct = productRepository.save(product.get());

        return ProductConverter.convertToProduct(updatedProduct);
    }

    @Transactional
    public void deleteProduct(Long merchantId, Long productId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId).orElseThrow(() -> new UserNotFoundException("User Not Found"));

        Optional<MembershipEntity> membershipEntity = membershipRepository.findByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active);

        if (membershipEntity.isEmpty()) {
            throw new MerchantAccessDeniedException("Access Denied");
        }

        ensureCanManageProducts(
                membershipEntity.get()
        );

        Optional<ProductEntity> product = productRepository.findByIdAndMerchantId(productId, merchantId);

        if (product.isEmpty()) {
            throw new ProductNotFoundException("Product Not found");
        }

        productRepository.delete(product.get());
    }

    @Transactional(readOnly = true)
    public long getProductCount(Long merchantId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        boolean hasAccess = membershipRepository.existsByUserIdAndMerchantIdAndStatus(
                user.getId(),
                merchantId,
                MembershipStatus.Active);

        if (!hasAccess) {
            throw new MerchantAccessDeniedException("You do not have access to this merchant");
        }

        return productRepository.countByMerchantId(merchantId);
    }

    private void ensureCanManageProducts(MembershipEntity membership) {
        if (membership.getRole() == MerchantRole.Employee) {
            throw new MerchantAccessDeniedException("You are not allowed to manage products");
        }
    }

    private void validateStockQuantity(int stockQuantity) {
        if (stockQuantity < 0) {
            throw new IllegalArgumentException("Stock quantity cannot be negative");
        }
    }

    private void validatePrice(BigDecimal price) {
        if (price == null) {
            throw new IllegalArgumentException("Product price is required");
        }

        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Product price cannot be negative");
        }
    }

    private String requireString(String value, String errorMessage) {
        if (value == null) {
            throw new IllegalArgumentException(errorMessage);
        }

        String normalized = value.trim();

        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(errorMessage);
        }

        return normalized;
    }

    private BigDecimal normalizeDimension(BigDecimal value, String label) {
        BigDecimal normalized = value == null ? DEFAULT_DIMENSION_CM : value.stripTrailingZeros();

        if (normalized.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(label + " must be greater than zero");
        }

        return normalized;
    }

    private void validatePagination(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Page number cannot be negative");
        }

        if (size < 1) {
            throw new IllegalArgumentException("Page size must be at least 1");
        }

        if (size > 100) {
            throw new IllegalArgumentException("Page size cannot exceed 100");
        }
    }

    private String generateUniqueSlug(Long merchantId, String productName) {
        String baseSlug = createSlug(productName);

        String candidate = baseSlug;
        int suffix = 2;

        while (
                productRepository.existsByMerchantIdAndSlug(merchantId, candidate)
        ) {
            String suffixText = "-" + suffix;
            candidate = truncateSlug(baseSlug, 180 - suffixText.length()) + suffixText;
            suffix++;
        }

        return candidate;
    }

    private String createSlug(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", "-")
                .replaceAll("^-+|-+$", "");

        if (normalized.isBlank()) {
            normalized = "product";
        }

        return truncateSlug(normalized, 180);
    }

    private String truncateSlug(String value, int maximumLength) {
        if (value.length() <= maximumLength) {
            return value;
        }

        return value.substring(0, maximumLength).replaceAll("-+$", "");
    }

    private List<String> normalizeImages(List<String> images) {
        if (images == null) {return new ArrayList<>();}

        List<String> normalized = new ArrayList<>();

        for (String image : images) {if (image == null) {continue;}

            String imageUrl = image.trim();

            if (imageUrl.isBlank()) {
                continue;
            }

            if (imageUrl.length() > 1000) {
                throw new IllegalArgumentException("An image URL cannot exceed 1000 characters");
            }

            if (!normalized.contains(imageUrl)) {
                normalized.add(imageUrl);
            }
        }

        if (normalized.size() > 10) {
            throw new IllegalArgumentException("A product can have at most 10 images");
        }

        return normalized;
    }
}
