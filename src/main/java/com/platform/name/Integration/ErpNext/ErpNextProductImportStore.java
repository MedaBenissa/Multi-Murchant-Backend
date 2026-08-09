package com.platform.name.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextProductSyncStatus;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextProductMappingEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextProductMappingRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class ErpNextProductImportStore {
    private final ProductRepository productRepository;
    private final ErpNextProductMappingRepository mappingRepository;

    public ErpNextProductImportStore(
            ProductRepository productRepository,
            ErpNextProductMappingRepository mappingRepository
    ) {
        this.productRepository = productRepository;
        this.mappingRepository = mappingRepository;
    }

    @Transactional
    public ImportResult importProducts(
            Long merchantId,
            ErpNextConnectionEntity connection,
            List<ErpNextRemoteProduct> remoteProducts,
            Instant syncedAt
    ) {
        int created = 0;
        int updated = 0;
        int conflicts = 0;

        for (ErpNextRemoteProduct remote : remoteProducts) {
            ErpNextProductMappingEntity mapping = mappingRepository
                    .findByConnectionIdAndRemoteItemCode(connection.getId(), remote.itemCode())
                    .orElse(null);

            if (mapping == null) {
                ProductEntity product = createProduct(merchantId, connection, remote);
                ProductEntity saved = productRepository.save(product);
                mappingRepository.save(ErpNextProductMappingEntity.builder()
                        .merchantId(merchantId)
                        .connectionId(connection.getId())
                        .productId(saved.getId())
                        .remoteItemCode(remote.itemCode())
                        .lastRemoteModified(remote.modifiedAt())
                        .lastSyncedAt(syncedAt)
                        .remoteSnapshotHash(ErpNextProductSnapshot.remote(remote))
                        .platformSnapshotHash(ErpNextProductSnapshot.platform(saved))
                        .syncStatus(ErpNextProductSyncStatus.Synced)
                        .build());
                created++;
                continue;
            }

            ProductEntity product = productRepository.findByIdAndMerchantId(mapping.getProductId(), merchantId)
                    .orElseThrow(() -> new IllegalStateException("Mapped platform product no longer exists"));
            String currentPlatformHash = ErpNextProductSnapshot.platform(product);
            String currentRemoteHash = ErpNextProductSnapshot.remote(remote);
            boolean locallyEdited = !currentPlatformHash.equals(mapping.getPlatformSnapshotHash());
            boolean remoteChanged = !currentRemoteHash.equals(mapping.getRemoteSnapshotHash());

            if (product.getColors() != null && !product.getColors().isEmpty()) {
                /*
                 * ERPNext currently maps one platform product to one ERP item. It has no
                 * per-color item/SKU mapping, so applying a single remote quantity would
                 * silently corrupt the local color-level inventory.
                 */
                mapping.setSyncStatus(ErpNextProductSyncStatus.Conflict);
                mapping.setConflictReason("Color variants manage inventory in the platform; configure per-color ERP mappings before syncing this product");
                mapping.setLastRemoteModified(remote.modifiedAt());
                mapping.setLastSyncedAt(syncedAt);
                mapping.setRemoteSnapshotHash(currentRemoteHash);
                mapping.setPlatformSnapshotHash(currentPlatformHash);
                mappingRepository.save(mapping);
                conflicts++;
                continue;
            }

            product.setStockQuantity(remote.availableQuantity());
            product.setUnitCost(optionalCost(remote.lastPurchaseRate()));
            if (locallyEdited && remoteChanged) {
                mapping.setSyncStatus(ErpNextProductSyncStatus.Conflict);
                mapping.setConflictReason("Product details changed in both the platform and ERPNext");
                conflicts++;
            } else if (locallyEdited) {
                mapping.setSyncStatus(ErpNextProductSyncStatus.Conflict);
                mapping.setConflictReason("Platform product details differ from ERPNext");
                conflicts++;
            } else {
                applyRemoteDetails(product, connection, remote);
                mapping.setSyncStatus(ErpNextProductSyncStatus.Synced);
                mapping.setConflictReason(null);
                updated++;
            }

            ProductEntity saved = productRepository.save(product);
            mapping.setLastRemoteModified(remote.modifiedAt());
            mapping.setLastSyncedAt(syncedAt);
            mapping.setRemoteSnapshotHash(currentRemoteHash);
            mapping.setPlatformSnapshotHash(ErpNextProductSnapshot.platform(saved));
            mappingRepository.save(mapping);
        }

        return new ImportResult(remoteProducts.size(), created, updated, conflicts);
    }

    private ProductEntity createProduct(
            Long merchantId,
            ErpNextConnectionEntity connection,
            ErpNextRemoteProduct remote
    ) {
        ProductEntity product = ProductEntity.builder()
                .merchantId(merchantId)
                .name(normalizeName(remote.itemName()))
                .slug(uniqueSlug(merchantId, remote.itemName()))
                .description(normalizeDescription(remote.description()))
                .price(price(remote.standardRate()))
                .unitCost(optionalCost(remote.lastPurchaseRate()))
                .stockQuantity(remote.availableQuantity())
                .productStatus(ProductStatus.Draft)
                .featured(false)
                .images(new ArrayList<>())
                .build();
        applyImage(product, connection, remote.imageUrl());
        return product;
    }

    private void applyRemoteDetails(
            ProductEntity product,
            ErpNextConnectionEntity connection,
            ErpNextRemoteProduct remote
    ) {
        product.setName(normalizeName(remote.itemName()));
        product.setDescription(normalizeDescription(remote.description()));
        product.setPrice(price(remote.standardRate()));
        product.setUnitCost(optionalCost(remote.lastPurchaseRate()));
        product.setStockQuantity(remote.availableQuantity());
        applyImage(product, connection, remote.imageUrl());
    }

    private void applyImage(ProductEntity product, ErpNextConnectionEntity connection, String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) {
            return;
        }
        try {
            URI base = URI.create(connection.getBaseUrl());
            URI image = base.resolve(imageUrl);
            if ("https".equalsIgnoreCase(image.getScheme()) && base.getHost().equalsIgnoreCase(image.getHost())) {
                product.setImages(new ArrayList<>(List.of(image.toString())));
            }
        } catch (RuntimeException ignored) {
            // Invalid remote images never block product synchronization.
        }
    }

    private String normalizeName(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isBlank()) return "ERPNext product";
        return normalized.length() <= 255 ? normalized : normalized.substring(0, 255);
    }

    private String normalizeDescription(String value) {
        String bounded = value == null ? "" : value.substring(0, Math.min(value.length(), 4000));
        String normalized = bounded
                .replaceAll("<[^>]*>", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (normalized.isBlank()) return "Imported from ERPNext";
        return normalized.length() <= 255 ? normalized : normalized.substring(0, 255);
    }

    private BigDecimal price(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value.max(BigDecimal.ZERO)).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal optionalCost(BigDecimal value) {
        if (value == null || value.signum() < 0) return null;
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private String uniqueSlug(Long merchantId, String name) {
        String base = Normalizer.normalize(name == null ? "product" : name, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isBlank()) base = "product";
        if (base.length() > 170) base = base.substring(0, 170).replaceAll("-+$", "");
        String candidate = base;
        int suffix = 2;
        while (productRepository.existsByMerchantIdAndSlug(merchantId, candidate)) {
            candidate = base + "-" + suffix++;
        }
        return candidate;
    }

    public record ImportResult(int processed, int created, int updated, int conflicts) {
    }
}
