package com.platform.name.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextConnectionStatus;
import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncAction;
import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOrderMappingEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOrderMappingRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextProductMappingRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductType;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

@Service
public class ErpNextOrderSyncQueue {
    private static final int MAX_ATTEMPTS = 6;

    private final ErpNextConnectionRepository connectionRepository;
    private final ErpNextOrderMappingRepository mappingRepository;
    private final ErpNextProductMappingRepository productMappingRepository;

    public ErpNextOrderSyncQueue(
            ErpNextConnectionRepository connectionRepository,
            ErpNextOrderMappingRepository mappingRepository,
            ErpNextProductMappingRepository productMappingRepository
    ) {
        this.connectionRepository = connectionRepository;
        this.mappingRepository = mappingRepository;
        this.productMappingRepository = productMappingRepository;
    }

    @Transactional
    public void enqueueCreate(OrderEntity order) {
        if (order.getItems().stream().anyMatch(item -> item.getProductType() == ProductType.Digital)) {
            return;
        }

        ErpNextConnectionEntity connection = connectionRepository.findByMerchantId(order.getMerchantId())
                .filter(item -> item.getStatus() == ErpNextConnectionStatus.Connected)
                .orElse(null);
        if (connection == null) return;

        List<Long> productIds = order.getItems().stream()
                .map(item -> item.getProductId())
                .distinct()
                .toList();
        if (productMappingRepository.findAllByMerchantIdAndProductIdIn(order.getMerchantId(), productIds).size()
                != productIds.size()) {
            return;
        }

        ErpNextOrderMappingEntity mapping = mappingRepository
                .findByMerchantIdAndOrderId(order.getMerchantId(), order.getId())
                .orElseGet(() -> ErpNextOrderMappingEntity.builder()
                        .merchantId(order.getMerchantId())
                        .connectionId(connection.getId())
                        .orderId(order.getId())
                        .build());
        mapping.setDesiredAction(ErpNextOrderSyncAction.Create);
        mapping.setSyncStatus(ErpNextOrderSyncStatus.Pending);
        mapping.setNextAttemptAt(Instant.now());
        mapping.setErrorCode(null);
        mapping.setErrorMessage(null);
        mappingRepository.save(mapping);
    }

    @Transactional
    public void enqueueCancel(OrderEntity order) {
        mappingRepository.findByMerchantIdAndOrderId(order.getMerchantId(), order.getId()).ifPresent(mapping -> {
            mapping.setDesiredAction(ErpNextOrderSyncAction.Cancel);
            mapping.setSyncStatus(ErpNextOrderSyncStatus.Pending);
            mapping.setNextAttemptAt(Instant.now());
            mapping.setErrorCode(null);
            mapping.setErrorMessage(null);
            mappingRepository.save(mapping);
        });
    }

    @Transactional
    public void enqueueFulfill(OrderEntity order) {
        enqueueCurrentState(order);
    }

    @Transactional
    public void enqueueInvoice(OrderEntity order) {
        enqueueCurrentState(order);
    }

    private void enqueueCurrentState(OrderEntity order) {
        mappingRepository.findByMerchantIdAndOrderId(order.getMerchantId(), order.getId()).ifPresent(mapping -> {
            mapping.setDesiredAction(desiredAction(order));
            mapping.setSyncStatus(ErpNextOrderSyncStatus.Pending);
            mapping.setNextAttemptAt(Instant.now());
            mapping.setErrorCode(null);
            mapping.setErrorMessage(null);
            mappingRepository.save(mapping);
        });
    }

    private ErpNextOrderSyncAction desiredAction(OrderEntity order) {
        boolean fulfill = order.getOrderStatus() == OrderStatus.Completed;
        boolean invoice = order.getPaymentStatus() == PaymentStatus.Paid;
        if (fulfill && invoice) return ErpNextOrderSyncAction.FulfillAndInvoice;
        if (fulfill) return ErpNextOrderSyncAction.Fulfill;
        if (invoice) return ErpNextOrderSyncAction.Invoice;
        return ErpNextOrderSyncAction.Create;
    }

    @Transactional
    public Optional<ErpNextOrderMappingEntity> claimNext() {
        Instant now = Instant.now();
        List<ErpNextOrderMappingEntity> candidates = mappingRepository
                .findAllBySyncStatusInAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                        List.of(
                                ErpNextOrderSyncStatus.Pending,
                                ErpNextOrderSyncStatus.RetryScheduled,
                                ErpNextOrderSyncStatus.Processing
                        ),
                        now,
                        PageRequest.of(0, 1)
                );
        if (candidates.isEmpty()) return Optional.empty();

        ErpNextOrderMappingEntity mapping = candidates.get(0);
        mapping.setSyncStatus(ErpNextOrderSyncStatus.Processing);
        mapping.setAttemptCount(mapping.getAttemptCount() + 1);
        mapping.setLastAttemptAt(now);
        mapping.setNextAttemptAt(now.plus(5, ChronoUnit.MINUTES));
        return Optional.of(mappingRepository.save(mapping));
    }

    @Transactional
    public void markSynced(
            Long mappingId,
            String remoteSalesOrderName,
            ErpNextOrderSyncAction completedAction
    ) {
        ErpNextOrderMappingEntity mapping = mappingRepository.findById(mappingId).orElseThrow();
        mapping.setRemoteSalesOrderName(remoteSalesOrderName);
        boolean newerActionIsPending = mapping.getDesiredAction() != completedAction;
        mapping.setSyncStatus(newerActionIsPending
                ? ErpNextOrderSyncStatus.Pending
                : ErpNextOrderSyncStatus.Synced);
        mapping.setLastSyncedAt(Instant.now());
        mapping.setNextAttemptAt(Instant.now());
        mapping.setErrorCode(null);
        mapping.setErrorMessage(null);
        mappingRepository.save(mapping);
    }

    @Transactional
    public void markFulfilled(Long mappingId, String remoteSalesOrderName, String remoteDeliveryNoteName) {
        ErpNextOrderMappingEntity mapping = mappingRepository.findById(mappingId).orElseThrow();
        mapping.setRemoteSalesOrderName(remoteSalesOrderName);
        mapping.setRemoteDeliveryNoteName(remoteDeliveryNoteName);
        boolean cancellationIsPending = mapping.getDesiredAction() != ErpNextOrderSyncAction.Fulfill;
        mapping.setSyncStatus(cancellationIsPending
                ? ErpNextOrderSyncStatus.Pending
                : ErpNextOrderSyncStatus.Synced);
        mapping.setLastSyncedAt(Instant.now());
        mapping.setNextAttemptAt(Instant.now());
        mapping.setErrorCode(null);
        mapping.setErrorMessage(null);
        mappingRepository.save(mapping);
    }

    @Transactional
    public void markDeliveryNoteCreated(Long mappingId, String remoteDeliveryNoteName) {
        ErpNextOrderMappingEntity mapping = mappingRepository.findById(mappingId).orElseThrow();
        mapping.setRemoteDeliveryNoteName(remoteDeliveryNoteName);
        mappingRepository.save(mapping);
    }

    @Transactional
    public void markSalesInvoiceCreated(Long mappingId, String remoteSalesInvoiceName) {
        ErpNextOrderMappingEntity mapping = mappingRepository.findById(mappingId).orElseThrow();
        mapping.setRemoteSalesInvoiceName(remoteSalesInvoiceName);
        mappingRepository.save(mapping);
    }

    @Transactional
    public void markPaymentEntryCreated(Long mappingId, String remotePaymentEntryName) {
        ErpNextOrderMappingEntity mapping = mappingRepository.findById(mappingId).orElseThrow();
        mapping.setRemotePaymentEntryName(remotePaymentEntryName);
        mappingRepository.save(mapping);
    }

    @Transactional
    public void markPaid(
            Long mappingId,
            String remoteSalesOrderName,
            String remoteDeliveryNoteName,
            String remoteSalesInvoiceName,
            String remotePaymentEntryName,
            ErpNextOrderSyncAction completedAction
    ) {
        ErpNextOrderMappingEntity mapping = mappingRepository.findById(mappingId).orElseThrow();
        mapping.setRemoteSalesOrderName(remoteSalesOrderName);
        mapping.setRemoteDeliveryNoteName(remoteDeliveryNoteName);
        mapping.setRemoteSalesInvoiceName(remoteSalesInvoiceName);
        mapping.setRemotePaymentEntryName(remotePaymentEntryName);
        boolean newerActionIsPending = mapping.getDesiredAction() != completedAction;
        mapping.setSyncStatus(newerActionIsPending
                ? ErpNextOrderSyncStatus.Pending
                : ErpNextOrderSyncStatus.Synced);
        mapping.setLastSyncedAt(Instant.now());
        mapping.setNextAttemptAt(Instant.now());
        mapping.setErrorCode(null);
        mapping.setErrorMessage(null);
        mappingRepository.save(mapping);
    }

    @Transactional
    public void markFailure(
            Long mappingId,
            ErpNextOrderSyncAction attemptedAction,
            String code,
            String message,
            boolean retryable
    ) {
        ErpNextOrderMappingEntity mapping = mappingRepository.findById(mappingId).orElseThrow();
        if (mapping.getDesiredAction() != attemptedAction) {
            mapping.setSyncStatus(ErpNextOrderSyncStatus.Pending);
            mapping.setNextAttemptAt(Instant.now());
            mapping.setErrorCode(null);
            mapping.setErrorMessage(null);
            mappingRepository.save(mapping);
            return;
        }
        boolean retry = retryable && mapping.getAttemptCount() < MAX_ATTEMPTS;
        mapping.setSyncStatus(retry ? ErpNextOrderSyncStatus.RetryScheduled : ErpNextOrderSyncStatus.Failed);
        mapping.setErrorCode(limit(code, 100));
        mapping.setErrorMessage(limit(message, 500));
        long delaySeconds = Math.min(900, 15L * (1L << Math.min(mapping.getAttemptCount(), 6)));
        mapping.setNextAttemptAt(Instant.now().plusSeconds(delaySeconds));
        mappingRepository.save(mapping);
    }

    @Transactional
    public void retry(Long merchantId, Long orderId) {
        ErpNextOrderMappingEntity mapping = mappingRepository.findByMerchantIdAndOrderId(merchantId, orderId)
                .orElseThrow(() -> new IllegalArgumentException("This order is not linked to ERPNext"));
        mapping.setAttemptCount(0);
        mapping.setSyncStatus(ErpNextOrderSyncStatus.Pending);
        mapping.setNextAttemptAt(Instant.now());
        mapping.setErrorCode(null);
        mapping.setErrorMessage(null);
        mappingRepository.save(mapping);
    }

    @Transactional
    public void retryConfigurationFailures(Long merchantId) {
        for (ErpNextOrderMappingEntity mapping : mappingRepository
                .findAllByMerchantIdAndSyncStatus(merchantId, ErpNextOrderSyncStatus.Failed)) {
            if (!"ERPNEXT_CONFIGURATION_REQUIRED".equals(mapping.getErrorCode())
                    && !"ERPNEXT_COMPANY_CONFIGURATION_REQUIRED".equals(mapping.getErrorCode())
                    && !"ERPNEXT_WAREHOUSE_CONFIGURATION_REQUIRED".equals(mapping.getErrorCode())
                    && !"ERPNEXT_PAYMENT_CONFIGURATION_REQUIRED".equals(mapping.getErrorCode())) {
                continue;
            }
            mapping.setAttemptCount(0);
            mapping.setSyncStatus(ErpNextOrderSyncStatus.Pending);
            mapping.setNextAttemptAt(Instant.now());
            mapping.setErrorCode(null);
            mapping.setErrorMessage(null);
            mappingRepository.save(mapping);
        }
    }

    private String limit(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
