package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextOrderSyncResponse;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOrderMappingEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOrderMappingRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ErpNextOrderSyncService {
    private final ErpNextMerchantAccessService accessService;
    private final ErpNextOrderMappingRepository repository;
    private final ErpNextOrderSyncQueue queue;

    public ErpNextOrderSyncService(
            ErpNextMerchantAccessService accessService,
            ErpNextOrderMappingRepository repository,
            ErpNextOrderSyncQueue queue
    ) {
        this.accessService = accessService;
        this.repository = repository;
        this.queue = queue;
    }

    @Transactional(readOnly = true)
    public ErpNextOrderSyncResponse status(Long merchantId, Long orderId, String subject) {
        accessService.requireIntegrationAdministrator(merchantId, subject);
        return response(find(merchantId, orderId));
    }

    public ErpNextOrderSyncResponse retry(Long merchantId, Long orderId, String subject) {
        accessService.requireIntegrationAdministrator(merchantId, subject);
        queue.retry(merchantId, orderId);
        return response(find(merchantId, orderId));
    }

    private ErpNextOrderMappingEntity find(Long merchantId, Long orderId) {
        return repository.findByMerchantIdAndOrderId(merchantId, orderId)
                .orElseThrow(() -> new ErpNextIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "ERPNEXT_ORDER_NOT_LINKED",
                        "This order is not linked to ERPNext"
                ));
    }

    private ErpNextOrderSyncResponse response(ErpNextOrderMappingEntity mapping) {
        return new ErpNextOrderSyncResponse(
                mapping.getOrderId(),
                mapping.getRemoteSalesOrderName(),
                mapping.getRemoteDeliveryNoteName(),
                mapping.getRemoteSalesInvoiceName(),
                mapping.getRemotePaymentEntryName(),
                mapping.getDesiredAction(),
                mapping.getSyncStatus(),
                mapping.getAttemptCount(),
                mapping.getLastAttemptAt(),
                mapping.getLastSyncedAt(),
                mapping.getErrorCode(),
                mapping.getErrorMessage()
        );
    }
}
