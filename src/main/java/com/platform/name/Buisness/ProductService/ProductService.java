package com.platform.name.Buisness.ProductService;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Product.ProductNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Buisness.ProductService.Digital.DigitalProductInventoryService;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Domain.Product.DigitalDeliveryType;
import com.platform.name.Domain.Product.Product;
import com.platform.name.Domain.Product.ProductCategory;
import com.platform.name.Domain.Product.ProductColor;
import com.platform.name.Domain.Product.ProductRR.CreateProductRequest;
import com.platform.name.Domain.Product.ProductRR.PaginationResponse;
import com.platform.name.Domain.Product.ProductRR.UpdateProductRequest;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipEntity;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductColorEmbeddable;
import com.platform.name.Persistence.Entity.Product.ProductCategoryEntity;
import com.platform.name.Persistence.Entity.Product.ProductCategoryRepository;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProductService {
    private static final BigDecimal DEFAULT_DIMENSION_CM = new BigDecimal("10.00");
    private static final BigDecimal MAX_MONEY = new BigDecimal("99999999999999999.99");
    private static final BigDecimal MAX_DIMENSION_CM = new BigDecimal("100000.00");
    private static final int MAX_PRODUCT_NAME_LENGTH = 255;
    private static final int MAX_PRODUCT_DESCRIPTION_LENGTH = 3000;
    private static final int MAX_PHYSICAL_IMAGES = 10;
    private static final int MAX_DIGITAL_IMAGES = 2;
    private static final int MAX_PRODUCT_COLORS = 20;
    private static final int MAX_IMAGES_PER_COLOR = 10;
    private static final int MAX_CATEGORY_NAME_LENGTH = 80;

    private final ProductRepository productRepository;
    private final ProductCategoryRepository productCategoryRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final DigitalProductInventoryService digitalInventoryService;

    @Transactional(readOnly = true)
    public PaginationResponse<Product> getAllProducts(
            Long merchantId,
            String authProviderId,
            int page,
            int size
    ) {
        UserEntity userEntity = userRepository.findByAuthProviderId(authProviderId)
                .orElseThrow(() -> new UserNotFoundException("User Not Found"));
        membershipRepository.findByUserIdAndMerchantIdAndStatus(
                        userEntity.getId(), merchantId, MembershipStatus.Active
                )
                .orElseThrow(() -> new MerchantAccessDeniedException("You do not have access to this Merchant"));

        validatePagination(page, size);
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<ProductEntity> productPage = productRepository.findAllByMerchantId(merchantId, pageable);
        List<Product> products = productPage.getContent().stream().map(this::toProduct).toList();

        return PaginationResponse.<Product>builder()
                .content(products)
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

    @Transactional(readOnly = true)
    public List<ProductCategory> getCategories(Long merchantId, String authProviderId) {
        requireMembership(merchantId, authProviderId);
        return productCategoryRepository.findAllByMerchantIdOrderByNameAsc(merchantId).stream()
                .map(category -> new ProductCategory(category.getId(), category.getName()))
                .toList();
    }

    @Transactional
    public Product createProduct(Long merchantId, CreateProductRequest request, String authProviderId) {
        MembershipEntity membership = requireMembership(merchantId, authProviderId);
        ensureCanManageProducts(membership);

        if (request == null) throw new IllegalArgumentException("Product details are required");
        String normalizedName = requireString(request.getName(), "Product name is required", MAX_PRODUCT_NAME_LENGTH, "Product name");
        String normalizedDescription = requireString(request.getDescription(), "Product description is required", MAX_PRODUCT_DESCRIPTION_LENGTH, "Product description");
        validatePrice(request.getPrice());
        validateUnitCost(request.getUnitCost());

        ProductType productType = request.getProductType() == null ? ProductType.Physical : request.getProductType();
        boolean digital = productType == ProductType.Digital;

        int stockQuantity;
        BigDecimal widthCM;
        BigDecimal heightCM;
        BigDecimal lengthCM;
        DigitalDeliveryType deliveryType;
        String digitalInstructions;

        if (digital) {
            stockQuantity = 0; // Digital stock is derived from available codes only.
            widthCM = DEFAULT_DIMENSION_CM;
            heightCM = DEFAULT_DIMENSION_CM;
            lengthCM = DEFAULT_DIMENSION_CM;
            deliveryType = request.getDigitalDeliveryType() == null
                    ? DigitalDeliveryType.Code
                    : request.getDigitalDeliveryType();
            if (deliveryType != DigitalDeliveryType.Code) {
                throw new IllegalArgumentException("Only code-based digital delivery is currently supported");
            }
            digitalInstructions = normalizeOptionalString(
                    request.getDigitalInstructions(), 4000, "Digital product instructions"
            );
        } else {
            validateStockQuantity(request.getStockQuantity());
            stockQuantity = request.getStockQuantity();
            widthCM = normalizeDimension(request.getWidthCM(), "Product width");
            heightCM = normalizeDimension(request.getHeightCM(), "Product height");
            lengthCM = normalizeDimension(request.getLengthCM(), "Product length");
            deliveryType = null;
            digitalInstructions = null;
        }

        List<String> normalizedImages = normalizeImages(request.getImages(), productType);
        List<ProductColorEmbeddable> normalizedColors = normalizeColors(
                request.getColors(), productType, normalizedImages
        );
        if (!digital && !normalizedColors.isEmpty()) {
            int colorStockQuantity = totalColorStock(normalizedColors);
            if (stockQuantity != colorStockQuantity) {
                throw new IllegalArgumentException("Product stock must equal the total stock assigned to its colors");
            }
        }
        ProductEntity product = ProductEntity.builder()
                .merchantId(merchantId)
                .category(resolveCategory(merchantId, request.getCategoryName()))
                .name(normalizedName)
                .slug(generateUniqueSlug(merchantId, normalizedName))
                .description(normalizedDescription)
                .price(request.getPrice())
                .unitCost(request.getUnitCost())
                .stockQuantity(stockQuantity)
                .productType(productType)
                .digitalDeliveryType(deliveryType)
                .digitalInstructions(digitalInstructions)
                .widthCM(widthCM)
                .heightCM(heightCM)
                .lengthCM(lengthCM)
                .fragile(!digital && Boolean.TRUE.equals(request.getFragile()))
                .allowInspection(!digital && Boolean.TRUE.equals(request.getAllowInspection()))
                .allowTesting(!digital && Boolean.TRUE.equals(request.getAllowTesting()))
                .productStatus(ProductStatus.Draft)
                .featured(Boolean.TRUE.equals(request.getFeatured()))
                .images(normalizedImages)
                .colors(normalizedColors)
                .build();

        ProductEntity savedProduct = productRepository.save(product);
        if (digital) {
            digitalInventoryService.addCodes(savedProduct, request.getDigitalCodes());
        }
        return toProduct(savedProduct);
    }

    @Transactional(readOnly = true)
    public Product getProduct(Long merchantId, Long productId, String authProviderId) {
        requireMembership(merchantId, authProviderId);
        return toProduct(requireProduct(merchantId, productId));
    }

    @Transactional
    public Product updateProduct(Long merchantId, Long productId, UpdateProductRequest request, String authProviderId) {
        MembershipEntity membership = requireMembership(merchantId, authProviderId);
        ensureCanManageProducts(membership);
        if (request == null) throw new IllegalArgumentException("Product details are required");
        boolean replaceAvailableDigitalCodes = Boolean.TRUE.equals(request.getReplaceAvailableDigitalCodes());
        ProductEntity product = replaceAvailableDigitalCodes
                ? productRepository.findAllByMerchantIdAndIdInForUpdate(merchantId, List.of(productId))
                        .stream()
                        .findFirst()
                        .orElseThrow(() -> new ProductNotFoundException("Product not found"))
                : requireProduct(merchantId, productId);

        if (request.getProductType() != null && request.getProductType() != product.getProductType()) {
            throw new IllegalArgumentException("Product type cannot be changed after the product is created");
        }

        if (request.getName() != null) {
            product.setName(requireString(request.getName(), "Product name cannot be empty", MAX_PRODUCT_NAME_LENGTH, "Product name"));
        }
        if (request.getCategoryName() != null) {
            product.setCategory(resolveCategory(merchantId, request.getCategoryName()));
        }
        if (request.getDescription() != null) {
            product.setDescription(requireString(request.getDescription(), "Product description cannot be empty", MAX_PRODUCT_DESCRIPTION_LENGTH, "Product description"));
        }
        if (request.getPrice() != null) {
            validatePrice(request.getPrice());
            product.setPrice(request.getPrice());
        }
        if (request.getUnitCost() != null) {
            validateUnitCost(request.getUnitCost());
            product.setUnitCost(request.getUnitCost());
        }

        List<String> effectiveImages = request.getImages() == null
                ? (product.getImages() == null ? List.of() : product.getImages())
                : normalizeImages(request.getImages(), product.getProductType());
        List<ProductColorEmbeddable> normalizedColors = request.getColors() == null
                ? null
                : normalizeColors(request.getColors(), product.getProductType(), effectiveImages);

        if (product.getProductType() == ProductType.Digital) {
            if (request.getStockQuantity() != null) {
                throw new IllegalArgumentException("Digital product stock is calculated from available codes");
            }
            if (request.getDigitalDeliveryType() != null && request.getDigitalDeliveryType() != DigitalDeliveryType.Code) {
                throw new IllegalArgumentException("Only code-based digital delivery is currently supported");
            }
            if (request.getDigitalInstructions() != null) {
                product.setDigitalInstructions(normalizeOptionalString(
                        request.getDigitalInstructions(), 4000, "Digital product instructions"
                ));
            }
            // Shipping-only attributes never apply to digital products.
            product.setDigitalDeliveryType(DigitalDeliveryType.Code);
            product.setFragile(false);
            product.setAllowInspection(false);
            product.setAllowTesting(false);
        } else {
            List<ProductColorEmbeddable> effectiveColors = normalizedColors == null
                    ? product.getColors()
                    : normalizedColors;
            boolean hasColorVariants = effectiveColors != null && !effectiveColors.isEmpty();
            if (hasColorVariants) {
                int colorStockQuantity = totalColorStock(effectiveColors);
                if (request.getStockQuantity() != null
                        && request.getStockQuantity() != colorStockQuantity) {
                    throw new IllegalArgumentException("Product stock must equal the total stock assigned to its colors");
                }
                product.setStockQuantity(colorStockQuantity);
            } else if (request.getStockQuantity() != null) {
                validateStockQuantity(request.getStockQuantity());
                product.setStockQuantity(request.getStockQuantity());
            }
            if (request.getWidthCM() != null) product.setWidthCM(normalizeDimension(request.getWidthCM(), "Product width"));
            if (request.getHeightCM() != null) product.setHeightCM(normalizeDimension(request.getHeightCM(), "Product height"));
            if (request.getLengthCM() != null) product.setLengthCM(normalizeDimension(request.getLengthCM(), "Product length"));
            if (request.getFragile() != null) product.setFragile(request.getFragile());
            if (request.getAllowInspection() != null) product.setAllowInspection(request.getAllowInspection());
            if (request.getAllowTesting() != null) product.setAllowTesting(request.getAllowTesting());
        }

        if (request.getProductStatus() != null) product.setProductStatus(request.getProductStatus());
        if (request.getFeatured() != null) product.setFeatured(request.getFeatured());
        if (request.getImages() != null) product.setImages(effectiveImages);
        if (normalizedColors != null) product.setColors(normalizedColors);

        ProductEntity updatedProduct = productRepository.save(product);
        if (product.getProductType() == ProductType.Digital) {
            if (replaceAvailableDigitalCodes) {
                digitalInventoryService.replaceAvailableCodes(updatedProduct, request.getDigitalCodes());
            } else if (request.getDigitalCodes() != null) {
                digitalInventoryService.addCodes(updatedProduct, request.getDigitalCodes());
            }
        }
        return toProduct(updatedProduct);
    }

    @Transactional
    public void deleteProduct(Long merchantId, Long productId, String authProviderId) {
        MembershipEntity membership = requireMembership(merchantId, authProviderId);
        ensureCanManageProducts(membership);
        ProductEntity product = productRepository
                .findAllByMerchantIdAndIdInForUpdate(merchantId, List.of(productId))
                .stream()
                .findFirst()
                .orElseThrow(() -> new ProductNotFoundException("Product not found"));
        if (product.getProductType() == ProductType.Digital) {
            DigitalProductInventoryService.InventorySummary inventory = digitalInventoryService.summary(productId);
            if (inventory.reserved() > 0 || inventory.delivered() > 0) {
                throw new IllegalStateException(
                        "A digital product with reserved or delivered codes cannot be deleted. Archive it instead."
                );
            }
            digitalInventoryService.purgeUnsoldCodes(product);
        }
        productRepository.delete(product);
    }

    @Transactional(readOnly = true)
    public long getProductCount(Long merchantId, String authProviderId) {
        requireMembership(merchantId, authProviderId);
        return productRepository.countByMerchantId(merchantId);
    }

    @Transactional(readOnly = true)
    public ProductEntity requireManagedProductEntity(Long merchantId, Long productId, String authProviderId) {
        MembershipEntity membership = requireMembership(merchantId, authProviderId);
        ensureCanManageProducts(membership);
        return requireProduct(merchantId, productId);
    }

    public Product toProduct(ProductEntity entity) {
        DigitalProductInventoryService.InventorySummary inventory = entity.getProductType() == ProductType.Digital
                ? digitalInventoryService.summary(entity.getId())
                : new DigitalProductInventoryService.InventorySummary(0, 0, 0, 0);
        return ProductConverter.convertToProduct(entity, inventory);
    }

    private MembershipEntity requireMembership(Long merchantId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId)
                .orElseThrow(() -> new UserNotFoundException("User Not Found"));
        return membershipRepository.findByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active)
                .orElseThrow(() -> new MerchantAccessDeniedException("You do not have access to this merchant"));
    }

    private ProductEntity requireProduct(Long merchantId, Long productId) {
        return productRepository.findByIdAndMerchantId(productId, merchantId)
                .orElseThrow(() -> new ProductNotFoundException("Product not found"));
    }

    private ProductCategoryEntity resolveCategory(Long merchantId, String rawCategoryName) {
        if (rawCategoryName == null || rawCategoryName.isBlank()) {
            return null;
        }

        String name = Normalizer.normalize(rawCategoryName, Normalizer.Form.NFKC)
                .trim()
                .replaceAll("\\s+", " ");
        if (name.isBlank()) return null;
        if (name.length() > MAX_CATEGORY_NAME_LENGTH) {
            throw new IllegalArgumentException("Category name cannot exceed " + MAX_CATEGORY_NAME_LENGTH + " characters");
        }
        if (name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Category name contains invalid characters");
        }

        String normalizedName = name.toLowerCase(Locale.ROOT);
        return productCategoryRepository.findByMerchantIdAndNormalizedName(merchantId, normalizedName)
                .orElseGet(() -> productCategoryRepository.save(ProductCategoryEntity.builder()
                        .merchantId(merchantId)
                        .name(name)
                        .normalizedName(normalizedName)
                        .build()));
    }

    private void ensureCanManageProducts(MembershipEntity membership) {
        if (membership.getRole() == MerchantRole.Employee) {
            throw new MerchantAccessDeniedException("You are not allowed to manage products");
        }
    }

    private void validateStockQuantity(int stockQuantity) {
        if (stockQuantity < 0) throw new IllegalArgumentException("Stock quantity cannot be negative");
    }

    private void validatePrice(BigDecimal price) {
        if (price == null) throw new IllegalArgumentException("Product price is required");
        validateCurrencyAmount(price, "Product price");
    }

    private void validateUnitCost(BigDecimal unitCost) {
        if (unitCost != null) validateCurrencyAmount(unitCost, "Product unit cost");
    }

    private void validateCurrencyAmount(BigDecimal amount, String label) {
        if (amount.compareTo(BigDecimal.ZERO) < 0 || amount.compareTo(MAX_MONEY) > 0 || amount.scale() > 2) {
            throw new IllegalArgumentException(label + " must be a non-negative amount with at most two decimal places");
        }
    }

    private String requireString(String value, String errorMessage, int maximumLength, String fieldName) {
        if (value == null) throw new IllegalArgumentException(errorMessage);
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(errorMessage);
        if (normalized.length() > maximumLength) {
            throw new IllegalArgumentException(fieldName + " cannot exceed " + maximumLength + " characters.");
        }
        return normalized;
    }

    private String normalizeOptionalString(String value, int maximumLength, String label) {
        if (value == null) return null;
        String normalized = value.trim();
        if (normalized.isEmpty()) return null;
        if (normalized.length() > maximumLength) {
            throw new IllegalArgumentException(label + " cannot exceed " + maximumLength + " characters");
        }
        return normalized;
    }

    private BigDecimal normalizeDimension(BigDecimal value, String label) {
        BigDecimal normalized = value == null ? DEFAULT_DIMENSION_CM : value.stripTrailingZeros();
        if (normalized.compareTo(BigDecimal.ZERO) <= 0 || normalized.compareTo(MAX_DIMENSION_CM) > 0 || normalized.scale() > 2) {
            throw new IllegalArgumentException(label + " must be greater than zero");
        }
        return normalized;
    }

    private void validatePagination(int page, int size) {
        if (page < 0) throw new IllegalArgumentException("Page number cannot be negative");
        if (size < 1) throw new IllegalArgumentException("Page size must be at least 1");
        if (size > 100) throw new IllegalArgumentException("Page size cannot exceed 100");
    }

    private String generateUniqueSlug(Long merchantId, String productName) {
        String baseSlug = createSlug(productName);
        String candidate = baseSlug;
        int suffix = 2;
        while (productRepository.existsByMerchantIdAndSlug(merchantId, candidate)) {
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
        if (normalized.isBlank()) normalized = "product";
        return truncateSlug(normalized, 180);
    }

    private String truncateSlug(String value, int maximumLength) {
        if (value.length() <= maximumLength) return value;
        return value.substring(0, maximumLength).replaceAll("-+$", "");
    }

    private List<String> normalizeImages(List<String> images, ProductType type) {
        if (images == null) return new ArrayList<>();
        List<String> normalized = new ArrayList<>();
        for (String image : images) {
            if (image == null) continue;
            String imageUrl = image.trim();
            if (imageUrl.isBlank()) continue;
            if (imageUrl.length() > 1000 || !(imageUrl.startsWith("https://") || imageUrl.startsWith("http://"))) throw new IllegalArgumentException("An image URL must be a valid HTTP URL");
            if (!normalized.contains(imageUrl)) normalized.add(imageUrl);
        }
        int maximum = type == ProductType.Digital ? MAX_DIGITAL_IMAGES : MAX_PHYSICAL_IMAGES;
        if (normalized.size() > maximum) {
            throw new IllegalArgumentException("A " + type.name().toLowerCase(Locale.ROOT) + " product can have at most " + maximum + " images");
        }
        return normalized;
    }

    private List<ProductColorEmbeddable> normalizeColors(
            List<ProductColor> colors,
            ProductType type,
            List<String> productImages
    ) {
        if (colors == null) return new ArrayList<>();
        if (type == ProductType.Digital && !colors.isEmpty()) {
            throw new IllegalArgumentException("Digital products cannot have color options");
        }
        if (colors.size() > MAX_PRODUCT_COLORS) {
            throw new IllegalArgumentException("A product can have at most " + MAX_PRODUCT_COLORS + " colors");
        }
        List<ProductColorEmbeddable> normalized = new ArrayList<>();
        Set<String> seenHexes = new HashSet<>();
        Set<String> seenNames = new HashSet<>();
        Set<String> seenSkus = new HashSet<>();
        Set<String> allowedImages = new HashSet<>(productImages == null ? List.of() : productImages);
        for (ProductColor color : colors) {
            if (color == null) throw new IllegalArgumentException("Each color must include a name and color value");
            String name = normalizeOptionalString(color.name(), 80, "Color name");
            String hex = color.hex() == null ? null : color.hex().trim().toUpperCase(Locale.ROOT);
            String sku = normalizeOptionalString(color.sku(), 120, "Color SKU");
            if (name == null || hex == null || !hex.matches("#[0-9A-F]{6}")
                    || !seenHexes.add(hex) || !seenNames.add(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Each color must have a unique name and six-digit hex value");
            }
            if (color.stockQuantity() < 0) {
                throw new IllegalArgumentException("Color stock cannot be negative");
            }
            if (sku != null && !seenSkus.add(sku.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Each color SKU must be unique");
            }
            validatePrice(color.price());
            validateUnitCost(color.unitCost());
            List<String> imageUrls = normalizeColorImageUrls(color.imageUrls(), allowedImages);
            normalized.add(new ProductColorEmbeddable(
                    name, hex, sku, imageUrls, color.price(), color.unitCost(), color.stockQuantity()
            ));
        }
        return normalized;
    }

    private int totalColorStock(List<ProductColorEmbeddable> colors) {
        int total = 0;
        try {
            for (ProductColorEmbeddable color : colors) {
                total = Math.addExact(total, color.getStockQuantity());
            }
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Total color stock is too large");
        }
        return total;
    }

    private List<String> normalizeColorImageUrls(List<String> values, Set<String> allowedImages) {
        if (values == null || values.isEmpty()) return new ArrayList<>();
        if (values.size() > MAX_IMAGES_PER_COLOR) {
            throw new IllegalArgumentException("Each color can have at most " + MAX_IMAGES_PER_COLOR + " images");
        }
        List<String> normalized = new ArrayList<>();
        for (String value : values) {
            if (value == null || value.isBlank()) continue;
            String image = value.trim();
            if (!allowedImages.contains(image)) {
                throw new IllegalArgumentException("Color images must be uploaded to this product first");
            }
            if (!normalized.contains(image)) normalized.add(image);
        }
        return normalized;
    }
}
