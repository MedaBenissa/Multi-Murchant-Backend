package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncAction;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOrderMappingEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextProductMappingEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextProductMappingRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@ConditionalOnProperty(
        name = "platform.integrations.erpnext.order-sync-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class ErpNextOrderSyncWorker {
    private final ErpNextOrderSyncQueue queue;
    private final ErpNextConnectionRepository connectionRepository;
    private final ErpNextProductMappingRepository productMappingRepository;
    private final OrderRepository orderRepository;
    private final ErpNextTokenService tokenService;
    private final ErpNextClient client;

    public ErpNextOrderSyncWorker(
            ErpNextOrderSyncQueue queue,
            ErpNextConnectionRepository connectionRepository,
            ErpNextProductMappingRepository productMappingRepository,
            OrderRepository orderRepository,
            ErpNextTokenService tokenService,
            ErpNextClient client
    ) {
        this.queue = queue;
        this.connectionRepository = connectionRepository;
        this.productMappingRepository = productMappingRepository;
        this.orderRepository = orderRepository;
        this.tokenService = tokenService;
        this.client = client;
    }

    @Scheduled(fixedDelayString = "${platform.integrations.erpnext.order-sync-delay-ms:5000}")
    public void synchronizeQueuedOrders() {
        for (int processed = 0; processed < 10; processed++) {
            ErpNextOrderMappingEntity mapping = queue.claimNext().orElse(null);
            if (mapping == null) return;
            try {
                synchronize(mapping);
            } catch (ErpNextIntegrationException exception) {
                String code = exception.getErrorCode();
                boolean retryable = code.equals("ERPNEXT_UNAVAILABLE")
                        || code.equals("ERPNEXT_RATE_LIMITED")
                        || code.equals("ERPNEXT_REQUEST_INTERRUPTED")
                        || code.equals("ERPNEXT_REQUEST_FAILED")
                        || code.equals("ERPNEXT_REAUTHENTICATION_REQUIRED");
                queue.markFailure(mapping.getId(), mapping.getDesiredAction(), code, exception.getReason(), retryable);
            } catch (RuntimeException exception) {
                queue.markFailure(
                        mapping.getId(),
                        mapping.getDesiredAction(),
                        "ERPNEXT_ORDER_SYNC_FAILED",
                        safeMessage(exception),
                        false
                );
            }
        }
    }

    private void synchronize(ErpNextOrderMappingEntity mapping) {
        ErpNextConnectionEntity connection = connectionRepository.findById(mapping.getConnectionId())
                .orElseThrow(() -> new IllegalStateException("ERPNext connection no longer exists"));
        OrderEntity order = orderRepository.findDetailsByIdAndMerchantId(mapping.getOrderId(), mapping.getMerchantId())
                .orElseThrow(() -> new IllegalStateException("Platform order no longer exists"));
        URI baseUri = URI.create(connection.getBaseUrl());
        String token = tokenService.validAccessToken(connection);
        String reference = platformReference(mapping);

        if (mapping.getDesiredAction() == ErpNextOrderSyncAction.Cancel || order.getOrderStatus() == OrderStatus.Cancelled) {
            cancel(mapping, baseUri, token, reference);
            return;
        }

        ErpNextSalesOrderResult remote = client.findSalesOrderByPlatformReference(baseUri, token, reference);
        if (remote == null) {
            List<Long> productIds = order.getItems().stream().map(item -> item.getProductId()).distinct().toList();
            Map<Long, ErpNextProductMappingEntity> productMappings = productMappingRepository
                    .findAllByMerchantIdAndProductIdIn(mapping.getMerchantId(), productIds)
                    .stream()
                    .collect(Collectors.toMap(ErpNextProductMappingEntity::getProductId, Function.identity()));
            if (productMappings.size() != productIds.size()) {
                throw new IllegalStateException("Import every ordered product from ERPNext before automatic order sync can run");
            }

            String customer = client.ensureCustomer(baseUri, token, order.getCustomerName(), order.getCustomerEmail());
            if (connection.getSelectedCompany() == null || connection.getSelectedWarehouse() == null) {
                throw new ErpNextIntegrationException(
                        org.springframework.http.HttpStatus.CONFLICT,
                        "ERPNEXT_CONFIGURATION_REQUIRED",
                        "Select the ERPNext company and warehouse before synchronizing orders"
                );
            }
            ErpNextOrderConfiguration configuration = new ErpNextOrderConfiguration(
                    connection.getSelectedCompany(),
                    connection.getSelectedWarehouse()
            );
            List<ErpNextSalesOrderItem> items = order.getItems().stream()
                    .map(item -> new ErpNextSalesOrderItem(
                            item.getColorSku() == null || item.getColorSku().isBlank()
                                    ? productMappings.get(item.getProductId()).getRemoteItemCode()
                                    : item.getColorSku(),
                            item.getQuantity(),
                            item.getUnitPrice()
                    ))
                    .toList();
            remote = client.createSalesOrder(baseUri, token, customer, configuration, reference, items);
        }

        if (remote.docstatus() == 0) {
            remote = client.submitSalesOrder(baseUri, token, remote.name());
        }
        if (remote.docstatus() != 1) {
            throw new IllegalStateException("ERPNext sales order is not submitted");
        }

        ErpNextOrderSyncAction action = mapping.getDesiredAction();
        boolean requiresFulfillment = action == ErpNextOrderSyncAction.Fulfill
                || action == ErpNextOrderSyncAction.FulfillAndInvoice;
        boolean requiresInvoice = action == ErpNextOrderSyncAction.Invoice
                || action == ErpNextOrderSyncAction.FulfillAndInvoice;
        ErpNextSalesOrderResult delivery = mapping.getRemoteDeliveryNoteName() == null
                ? null
                : client.getDeliveryNote(baseUri, token, mapping.getRemoteDeliveryNoteName());

        if (requiresFulfillment && !client.isSalesOrderFullyDelivered(baseUri, token, remote.name())) {
            client.ensureSalesOrderStockAvailable(baseUri, token, remote.name());
            if (delivery == null) {
                delivery = client.createDeliveryNote(baseUri, token, remote.name(), reference);
                queue.markDeliveryNoteCreated(mapping.getId(), delivery.name());
            }
            if (delivery.docstatus() == 0) {
                delivery = client.refreshDraftDeliveryNoteFromSalesOrder(
                        baseUri, token, delivery.name(), remote.name()
                );
                delivery = client.submitDeliveryNote(baseUri, token, delivery.name());
            }
            if (delivery.docstatus() != 1) {
                throw new IllegalStateException("ERPNext delivery note is not submitted");
            }
            if (!client.isSalesOrderFullyDelivered(baseUri, token, remote.name())) {
                throw new IllegalStateException("ERPNext sales order is not fully delivered");
            }
        }

        if (action == ErpNextOrderSyncAction.Fulfill) {
            queue.markFulfilled(mapping.getId(), remote.name(), delivery == null ? null : delivery.name());
            return;
        }

        if (requiresInvoice) {
            ErpNextSalesOrderResult invoice = mapping.getRemoteSalesInvoiceName() == null
                    ? client.findSalesInvoiceByPlatformReference(baseUri, token, reference)
                    : client.getSalesInvoice(baseUri, token, mapping.getRemoteSalesInvoiceName());
            if (invoice == null) {
                String submittedDeliveryName = delivery != null && delivery.docstatus() == 1
                        ? delivery.name()
                        : null;
                invoice = client.createSalesInvoice(
                        baseUri, token, remote.name(), submittedDeliveryName, reference
                );
            }
            queue.markSalesInvoiceCreated(mapping.getId(), invoice.name());
            if (invoice.docstatus() == 0) {
                invoice = client.submitSalesInvoice(baseUri, token, invoice.name());
            }
            if (invoice.docstatus() != 1) {
                throw new IllegalStateException("ERPNext sales invoice is not submitted");
            }
            if (!client.isSalesOrderFullyBilled(baseUri, token, remote.name())) {
                throw new IllegalStateException("ERPNext sales order is not fully billed");
            }
            ErpNextSalesOrderResult payment = mapping.getRemotePaymentEntryName() == null
                    ? client.findPaymentEntryByPlatformReference(baseUri, token, reference, invoice.name())
                    : client.getPaymentEntry(baseUri, token, mapping.getRemotePaymentEntryName());
            if (!client.isSalesInvoicePaid(baseUri, token, invoice.name())) {
                requirePaymentConfiguration(connection);
                if (payment == null) {
                    payment = client.createPaymentEntry(
                            baseUri,
                            token,
                            invoice.name(),
                            connection.getSelectedPaymentMode(),
                            connection.getSelectedReceivingAccount(),
                            connection.getSelectedReceivingAccountCurrency(),
                            reference
                    );
                    queue.markPaymentEntryCreated(mapping.getId(), payment.name());
                }
                if (payment.docstatus() == 0) {
                    payment = client.submitPaymentEntry(baseUri, token, payment.name());
                }
                if (payment.docstatus() != 1) {
                    throw new IllegalStateException("ERPNext payment entry is not submitted");
                }
                if (!client.isSalesInvoicePaid(baseUri, token, invoice.name())) {
                    throw new IllegalStateException("ERPNext sales invoice still has an outstanding balance");
                }
            }
            queue.markPaid(
                    mapping.getId(),
                    remote.name(),
                    delivery == null ? null : delivery.name(),
                    invoice.name(),
                    payment == null ? null : payment.name(),
                    action
            );
            return;
        }
        queue.markSynced(mapping.getId(), remote.name(), ErpNextOrderSyncAction.Create);
    }

    private void cancel(ErpNextOrderMappingEntity mapping, URI baseUri, String token, String reference) {
        ErpNextSalesOrderResult invoice = mapping.getRemoteSalesInvoiceName() == null
                ? client.findSalesInvoiceByPlatformReference(baseUri, token, reference)
                : client.getSalesInvoice(baseUri, token, mapping.getRemoteSalesInvoiceName());
        ErpNextSalesOrderResult payment = mapping.getRemotePaymentEntryName() == null
                ? (invoice == null
                        ? null
                        : client.findPaymentEntryByPlatformReference(
                                baseUri, token, reference, invoice.name()
                        ))
                : client.getPaymentEntry(baseUri, token, mapping.getRemotePaymentEntryName());
        if (payment != null && payment.docstatus() == 1) {
            client.cancelPaymentEntry(baseUri, token, payment.name());
        }
        if (invoice != null && invoice.docstatus() == 1) {
            client.cancelSalesInvoice(baseUri, token, invoice.name());
        }
        ErpNextSalesOrderResult delivery = mapping.getRemoteDeliveryNoteName() == null
                ? null
                : client.getDeliveryNote(baseUri, token, mapping.getRemoteDeliveryNoteName());
        if (delivery != null && delivery.docstatus() == 1) {
            client.cancelDeliveryNote(baseUri, token, delivery.name());
        }
        ErpNextSalesOrderResult remote = client.findSalesOrderByPlatformReference(baseUri, token, reference);
        if (remote == null) {
            queue.markSynced(mapping.getId(), mapping.getRemoteSalesOrderName(), ErpNextOrderSyncAction.Cancel);
            return;
        }
        if (remote.docstatus() == 1) client.cancelSalesOrder(baseUri, token, remote.name());
        queue.markSynced(mapping.getId(), remote.name(), ErpNextOrderSyncAction.Cancel);
    }

    private String platformReference(ErpNextOrderMappingEntity mapping) {
        return "PLATFORM-" + mapping.getMerchantId() + "-" + mapping.getOrderId();
    }

    private void requirePaymentConfiguration(ErpNextConnectionEntity connection) {
        if (connection.getSelectedPaymentMode() == null
                || connection.getSelectedReceivingAccount() == null
                || connection.getSelectedReceivingAccountCurrency() == null) {
            throw new ErpNextIntegrationException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "ERPNEXT_PAYMENT_CONFIGURATION_REQUIRED",
                    "Select the ERPNext payment mode and receiving account before marking platform orders as paid"
            );
        }
    }

    private String safeMessage(RuntimeException exception) {
        return "ERPNext order synchronization failed";
    }
}
