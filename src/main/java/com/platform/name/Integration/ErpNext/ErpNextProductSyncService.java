package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.ErpNextSyncJobType;
import com.platform.name.Domain.Integration.ErpNext.RR.ImportErpNextProductsRequest;
import com.platform.name.Domain.Integration.ErpNext.RR.ImportErpNextProductsResponse;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextSyncJobEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOrderMappingRepository;
import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncStatus;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.List;

@Service
public class ErpNextProductSyncService {
    private final ErpNextMerchantAccessService accessService;
    private final ErpNextConnectionStore connectionStore;
    private final ErpNextTokenService tokenService;
    private final ErpNextClient client;
    private final ErpNextSyncJobStore jobStore;
    private final ErpNextProductImportStore importStore;
    private final ErpNextOrderMappingRepository orderMappingRepository;

    public ErpNextProductSyncService(
            ErpNextMerchantAccessService accessService,
            ErpNextConnectionStore connectionStore,
            ErpNextTokenService tokenService,
            ErpNextClient client,
            ErpNextSyncJobStore jobStore,
            ErpNextProductImportStore importStore,
            ErpNextOrderMappingRepository orderMappingRepository
    ) {
        this.accessService = accessService;
        this.connectionStore = connectionStore;
        this.tokenService = tokenService;
        this.client = client;
        this.jobStore = jobStore;
        this.importStore = importStore;
        this.orderMappingRepository = orderMappingRepository;
    }

    public ImportErpNextProductsResponse importProducts(
            Long merchantId,
            String authProviderSubject,
            ImportErpNextProductsRequest request
    ) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        if (orderMappingRepository.existsByMerchantIdAndSyncStatusIn(
                merchantId,
                List.of(
                        ErpNextOrderSyncStatus.Pending,
                        ErpNextOrderSyncStatus.Processing,
                        ErpNextOrderSyncStatus.RetryScheduled
                )
        )) {
            throw new ErpNextIntegrationException(
                    HttpStatus.CONFLICT,
                    "ERPNEXT_ORDERS_PENDING",
                    "Resolve pending ERPNext orders before refreshing platform inventory"
            );
        }
        List<String> itemCodes = request.itemCodes().stream().map(String::trim).distinct().toList();
        ErpNextConnectionEntity connection = connectionStore.find(merchantId)
                .orElseThrow(() -> new ErpNextIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "ERPNEXT_NOT_CONNECTED",
                        "Connect ERPNext before importing products"
                ));
        if (connection.getSelectedWarehouse() == null) {
            throw new ErpNextIntegrationException(
                    HttpStatus.CONFLICT,
                    "ERPNEXT_CONFIGURATION_REQUIRED",
                    "Select the ERPNext company and warehouse before importing products"
            );
        }
        ErpNextSyncJobEntity job = jobStore.start(
                merchantId,
                connection,
                authProviderSubject,
                ErpNextSyncJobType.ProductPull
        );

        try {
            String token = tokenService.validAccessToken(connection);
            List<ErpNextRemoteProduct> remoteProducts = client.fetchProductsByCodes(
                    URI.create(connection.getBaseUrl()),
                    token,
                    itemCodes,
                    connection.getSelectedWarehouse()
            );
            if (remoteProducts.size() != itemCodes.size()) {
                throw new ErpNextIntegrationException(
                        HttpStatus.CONFLICT,
                        "ERPNEXT_PRODUCTS_CHANGED",
                        "One or more selected ERPNext products are no longer available"
                );
            }

            Instant completedAt = Instant.now();
            ErpNextProductImportStore.ImportResult result = importStore.importProducts(
                    merchantId,
                    connection,
                    remoteProducts,
                    completedAt
            );
            jobStore.complete(job, result.processed(), result.created(), result.updated(), result.conflicts());
            connectionStore.markSynced(connection, completedAt);
            return new ImportErpNextProductsResponse(
                    job.getId(),
                    result.processed(),
                    result.created(),
                    result.updated(),
                    result.conflicts(),
                    completedAt
            );
        } catch (RuntimeException exception) {
            jobStore.fail(job, exception);
            throw exception;
        }
    }
}
