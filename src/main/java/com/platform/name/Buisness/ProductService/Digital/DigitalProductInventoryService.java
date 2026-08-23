package com.platform.name.Buisness.ProductService.Digital;

import com.platform.name.Config.Product.DigitalProductProperties;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.DigitalCodeStatus;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;
import com.platform.name.Persistence.Entity.Product.Digital.DigitalProductCodeEntity;
import com.platform.name.Persistence.Entity.Product.Digital.DigitalProductCodeRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DigitalProductInventoryService {
    private final DigitalProductCodeRepository codeRepository;
    private final ProductRepository productRepository;
    private final DigitalProductCodeCipher cipher;
    private final DigitalProductProperties properties;

    @Transactional
    public InventorySummary addCodes(ProductEntity product, List<String> rawCodes) {
        requireDigital(product);
        List<String> codes = normalizeCodes(rawCodes);
        if (codes.isEmpty()) return summary(product.getId());

        long existing = codeRepository.countByProduct_Id(product.getId());
        if (existing + codes.size() > properties.getMaximumCodesPerProduct()) {
            throw new IllegalArgumentException(
                    "A digital product can contain at most " + properties.getMaximumCodesPerProduct() + " codes"
            );
        }

        Set<String> requestHashes = new HashSet<>();
        List<DigitalProductCodeEntity> entities = new ArrayList<>();
        for (String code : codes) {
            String hash = cipher.sha256(code);
            if (!requestHashes.add(hash) || codeRepository.existsByMerchantIdAndCodeHash(product.getMerchantId(), hash)) {
                throw new IllegalArgumentException("Duplicate digital product code detected");
            }
            entities.add(DigitalProductCodeEntity.builder()
                    .product(product)
                    .merchantId(product.getMerchantId())
                    .encryptedCode(cipher.encrypt(code, associatedData(product.getMerchantId(), product.getId(), hash)))
                    .codeHash(hash)
                    .codeHint(mask(code))
                    .status(DigitalCodeStatus.Available)
                    .build());
        }

        try {
            codeRepository.saveAll(entities);
            product.setStockQuantity(Math.toIntExact(codeRepository.countByProduct_IdAndStatus(
                    product.getId(), DigitalCodeStatus.Available
            )));
            productRepository.save(product);
        } catch (DataIntegrityViolationException exception) {
            throw new IllegalArgumentException("Duplicate digital product code detected", exception);
        }
        return summary(product.getId());
    }

    /**
     * Rotates inventory without ever touching codes assigned to an order.
     * Available and previously revoked codes are permanently removed; reserved
     * and delivered rows remain as the audit trail and customer entitlement.
     * The enclosing product lock prevents checkout from selecting a code while
     * this replacement is in progress.
     */
    @Transactional
    public InventorySummary replaceAvailableCodes(ProductEntity product, List<String> rawCodes) {
        requireDigital(product);
        List<String> codes = normalizeCodes(rawCodes);
        if (codes.isEmpty()) {
            throw new IllegalArgumentException("Add at least one replacement digital product code");
        }

        List<DigitalProductCodeEntity> replaceable = codeRepository.findReplaceableForUpdate(product.getId());
        Set<String> retiredHashes = replaceable.stream()
                .map(DigitalProductCodeEntity::getCodeHash)
                .collect(Collectors.toSet());

        Set<String> requestHashes = new HashSet<>();
        List<DigitalProductCodeEntity> replacements = new ArrayList<>();
        for (String code : codes) {
            String hash = cipher.sha256(code);
            if (!requestHashes.add(hash)
                    || retiredHashes.contains(hash)
                    || codeRepository.existsByMerchantIdAndCodeHash(product.getMerchantId(), hash)) {
                throw new IllegalArgumentException("Duplicate digital product code detected");
            }
            replacements.add(DigitalProductCodeEntity.builder()
                    .product(product)
                    .merchantId(product.getMerchantId())
                    .encryptedCode(cipher.encrypt(code, associatedData(product.getMerchantId(), product.getId(), hash)))
                    .codeHash(hash)
                    .codeHint(mask(code))
                    .status(DigitalCodeStatus.Available)
                    .build());
        }

        long retained = codeRepository.countByProduct_Id(product.getId()) - replaceable.size();
        if (retained + replacements.size() > properties.getMaximumCodesPerProduct()) {
            throw new IllegalArgumentException(
                    "A digital product can contain at most " + properties.getMaximumCodesPerProduct() + " codes"
            );
        }

        codeRepository.deleteAll(replaceable);
        try {
            codeRepository.saveAll(replacements);
            product.setStockQuantity(Math.toIntExact(replacements.size()));
            productRepository.save(product);
        } catch (DataIntegrityViolationException exception) {
            throw new IllegalArgumentException("Duplicate digital product code detected", exception);
        }
        return summary(product.getId());
    }

    @Transactional(readOnly = true)
    public InventorySummary summary(Long productId) {
        return new InventorySummary(
                codeRepository.countByProduct_IdAndStatus(productId, DigitalCodeStatus.Available),
                codeRepository.countByProduct_IdAndStatus(productId, DigitalCodeStatus.Reserved),
                codeRepository.countByProduct_IdAndStatus(productId, DigitalCodeStatus.Delivered),
                codeRepository.countByProduct_IdAndStatus(productId, DigitalCodeStatus.Revoked)
        );
    }

    @Transactional
    public void purgeUnsoldCodes(ProductEntity product) {
        requireDigital(product);
        InventorySummary inventory = summary(product.getId());
        if (inventory.reserved() > 0 || inventory.delivered() > 0) {
            throw new IllegalStateException(
                    "A digital product with reserved or delivered codes cannot be deleted"
            );
        }
        codeRepository.deleteAllByProduct_Id(product.getId());
        product.setStockQuantity(0);
    }

    @Transactional(readOnly = true)
    public List<CodeSummary> listCodes(ProductEntity product) {
        requireDigital(product);
        return codeRepository.findAllByProduct_IdOrderByIdAsc(product.getId()).stream()
                .map(code -> new CodeSummary(
                        code.getId(),
                        code.getCodeHint(),
                        code.getStatus(),
                        code.getReservedOrderId(),
                        code.getDeliveredOrderId(),
                        code.getCreatedAt(),
                        code.getDeliveredAt()
                ))
                .toList();
    }

    @Transactional
    public void revokeAvailableCode(ProductEntity product, Long codeId) {
        requireDigital(product);
        DigitalProductCodeEntity code = codeRepository
                .findAllByIdsAndMerchantIdForUpdate(List.of(codeId), product.getMerchantId())
                .stream()
                .filter(candidate -> candidate.getProduct().getId().equals(product.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Digital product code not found"));
        if (code.getStatus() != DigitalCodeStatus.Available) {
            throw new IllegalStateException("Only an available code can be revoked");
        }
        code.setStatus(DigitalCodeStatus.Revoked);
        product.setStockQuantity(Math.max(0, product.getStockQuantity() - 1));
        productRepository.save(product);
    }

    /**
     * Reserves exactly one code per ordered digital unit. Product rows are already locked by OrderService,
     * and the code query is locked as well, so two concurrent checkouts cannot receive the same code.
     */
    @Transactional
    public void reserveForOrder(OrderEntity order, Map<Long, ProductEntity> productsById) {
        for (OrderItemEntity item : order.getItems()) {
            ProductEntity product = productsById.get(item.getProductId());
            if (product == null || product.getProductType() != ProductType.Digital) continue;

            List<DigitalProductCodeEntity> available = codeRepository.findAvailableForUpdate(
                    product.getId(), PageRequest.of(0, item.getQuantity())
            );
            if (available.size() != item.getQuantity()) {
                throw new IllegalStateException("Insufficient digital codes for product: " + product.getName());
            }
            Instant now = Instant.now();
            for (DigitalProductCodeEntity code : available) {
                code.setStatus(DigitalCodeStatus.Reserved);
                code.setReservedOrderId(order.getId());
                code.setReservedAt(now);
            }
            product.setStockQuantity(product.getStockQuantity() - item.getQuantity());
        }
    }

    @Transactional
    public void deliverForPaidOrder(OrderEntity order) {
        if (order == null || order.getId() == null || order.getPaymentStatus() != PaymentStatus.Paid) return;
        List<DigitalProductCodeEntity> reserved = codeRepository.findReservedForOrderForUpdate(order.getId());
        if (reserved.isEmpty()) return;
        Instant now = order.getPaidAt() == null ? Instant.now() : order.getPaidAt();
        for (DigitalProductCodeEntity code : reserved) {
            code.setStatus(DigitalCodeStatus.Delivered);
            code.setDeliveredOrderId(order.getId());
            code.setDeliveredAt(now);
        }
    }

    @Transactional
    public void releaseForCancelledOrder(OrderEntity order, Map<Long, ProductEntity> productsById) {
        if (order == null || order.getId() == null) return;
        List<DigitalProductCodeEntity> reserved = codeRepository.findReservedForOrderForUpdate(order.getId());
        if (reserved.isEmpty()) return;

        Map<Long, Long> releasedByProduct = new HashMap<>();
        for (DigitalProductCodeEntity code : reserved) {
            Long productId = code.getProduct().getId();
            code.setStatus(DigitalCodeStatus.Available);
            code.setReservedOrderId(null);
            code.setReservedAt(null);
            releasedByProduct.merge(productId, 1L, Long::sum);
        }
        for (Map.Entry<Long, Long> released : releasedByProduct.entrySet()) {
            ProductEntity product = productsById.get(released.getKey());
            if (product != null) {
                product.setStockQuantity(Math.addExact(product.getStockQuantity(), Math.toIntExact(released.getValue())));
            }
        }
    }

    @Transactional(readOnly = true)
    public List<DeliveredProduct> deliveredForOrder(OrderEntity order) {
        if (order == null || order.getId() == null || order.getPaymentStatus() != PaymentStatus.Paid) return List.of();
        List<DigitalProductCodeEntity> delivered = codeRepository
                .findAllByDeliveredOrderIdAndStatusOrderByIdAsc(order.getId(), DigitalCodeStatus.Delivered);
        if (delivered.isEmpty()) return List.of();

        Map<Long, OrderItemEntity> itemsByProduct = order.getItems().stream()
                .collect(Collectors.toMap(OrderItemEntity::getProductId, Function.identity(), (first, ignored) -> first));
        Map<Long, List<DigitalProductCodeEntity>> byProduct = delivered.stream()
                .collect(Collectors.groupingBy(code -> code.getProduct().getId(), LinkedHashMap::new, Collectors.toList()));

        List<DeliveredProduct> result = new ArrayList<>();
        for (Map.Entry<Long, List<DigitalProductCodeEntity>> entry : byProduct.entrySet()) {
            OrderItemEntity item = itemsByProduct.get(entry.getKey());
            if (item == null) continue;
            List<String> codes = entry.getValue().stream()
                    .map(code -> cipher.decrypt(
                            code.getEncryptedCode(),
                            associatedData(code.getMerchantId(), code.getProduct().getId(), code.getCodeHash())
                    ))
                    .toList();
            result.add(new DeliveredProduct(
                    item.getProductId(),
                    item.getProductName(),
                    item.getDigitalInstructions(),
                    codes
            ));
        }
        return List.copyOf(result);
    }

    private List<String> normalizeCodes(List<String> rawCodes) {
        if (rawCodes == null) return List.of();
        if (rawCodes.size() > properties.getMaximumCodesPerRequest()) {
            throw new IllegalArgumentException(
                    "You can add at most " + properties.getMaximumCodesPerRequest() + " codes at once"
            );
        }
        List<String> normalized = new ArrayList<>();
        for (String raw : rawCodes) {
            if (raw == null) continue;
            String code = raw.trim();
            if (code.isEmpty()) continue;
            if (code.length() > properties.getMaximumCodeLength()) {
                throw new IllegalArgumentException(
                        "A digital product code cannot exceed " + properties.getMaximumCodeLength() + " characters"
                );
            }
            normalized.add(code);
        }
        return normalized;
    }

    private void requireDigital(ProductEntity product) {
        if (product == null || product.getProductType() != ProductType.Digital) {
            throw new IllegalArgumentException("This product is not a digital product");
        }
    }

    private String associatedData(Long merchantId, Long productId, String hash) {
        return "digital-code:merchant:" + merchantId + ":product:" + productId + ":hash:" + hash;
    }

    private String mask(String code) {
        if (code == null || code.length() <= 4) return "••••";
        int visible = Math.min(4, code.length() - 4);
        return "••••" + code.substring(code.length() - visible);
    }

    public record InventorySummary(long available, long reserved, long delivered, long revoked) {
        public long total() {
            return available + reserved + delivered + revoked;
        }
    }

    public record CodeSummary(
            Long id,
            String hint,
            DigitalCodeStatus status,
            Long reservedOrderId,
            Long deliveredOrderId,
            Instant createdAt,
            Instant deliveredAt
    ) {
    }

    public record DeliveredProduct(
            Long productId,
            String productName,
            String instructions,
            List<String> codes
    ) {
    }
}
