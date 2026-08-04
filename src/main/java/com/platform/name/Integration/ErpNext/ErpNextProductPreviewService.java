package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.ErpNextSyncJobType;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextProductPreviewItem;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextProductPreviewResponse;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextSyncJobEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.List;

@Service
public class ErpNextProductPreviewService {
    private final ErpNextMerchantAccessService accessService;
    private final ErpNextConnectionStore connectionStore;
    private final ErpNextTokenService tokenService;
    private final ErpNextClient client;
    private final ErpNextSyncJobStore jobStore;

    public ErpNextProductPreviewService(
            ErpNextMerchantAccessService accessService,
            ErpNextConnectionStore connectionStore,
            ErpNextTokenService tokenService,
            ErpNextClient client,
            ErpNextSyncJobStore jobStore
    ) {
        this.accessService = accessService;
        this.connectionStore = connectionStore;
        this.tokenService = tokenService;
        this.client = client;
        this.jobStore = jobStore;
    }

    public ErpNextProductPreviewResponse preview(
            Long merchantId,
            String authProviderSubject,
            int offset,
            int limit
    ) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        int safeOffset = Math.max(0, offset);
        int safeLimit = Math.max(1, Math.min(limit, 100));

        ErpNextConnectionEntity connection = connectionStore.find(merchantId)
                .orElseThrow(() -> new ErpNextIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "ERPNEXT_NOT_CONNECTED",
                        "Connect ERPNext before previewing products"
                ));
        if (connection.getSelectedWarehouse() == null) {
            throw new ErpNextIntegrationException(
                    HttpStatus.CONFLICT,
                    "ERPNEXT_CONFIGURATION_REQUIRED",
                    "Select the ERPNext company and warehouse before checking products"
            );
        }
        ErpNextSyncJobEntity job = jobStore.start(
                merchantId,
                connection,
                authProviderSubject,
                ErpNextSyncJobType.ProductPreview
        );

        try {
            String accessToken = tokenService.validAccessToken(connection);
            List<ErpNextRemoteProduct> remoteProducts = client.fetchProducts(
                    URI.create(connection.getBaseUrl()),
                    accessToken,
                    safeOffset,
                    safeLimit,
                    connection.getSelectedWarehouse()
            );
            Instant fetchedAt = Instant.now();
            jobStore.complete(job, remoteProducts.size());
            connectionStore.markSynced(connection, fetchedAt);

            List<ErpNextProductPreviewItem> items = remoteProducts.stream()
                    .map(product -> new ErpNextProductPreviewItem(
                            product.itemCode(),
                            product.itemName(),
                            product.description(),
                            product.itemGroup(),
                            product.stockUom(),
                            product.imageUrl(),
                            product.standardRate(),
                            product.lastPurchaseRate(),
                            product.availableQuantity(),
                            product.modifiedAt()
                    ))
                    .toList();
            boolean hasMore = items.size() == safeLimit;
            return new ErpNextProductPreviewResponse(
                    job.getId(),
                    safeOffset,
                    safeLimit,
                    hasMore ? safeOffset + safeLimit : null,
                    hasMore,
                    fetchedAt,
                    items
            );
        } catch (RuntimeException exception) {
            jobStore.fail(job, exception);
            throw exception;
        }
    }
}
