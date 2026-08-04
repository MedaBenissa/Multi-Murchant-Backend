package com.platform.name.Integration.ErpNext;

import com.platform.name.Domain.Integration.ErpNext.ErpNextOrderSyncAction;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextConnectionRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextOrderMappingEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.ErpNextProductMappingRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ErpNextOrderSyncWorkerTests {
    @Test
    void adoptsManualFulfillmentWhenTheSalesOrderIsFullyDelivered() {
        ErpNextOrderSyncQueue queue = mock(ErpNextOrderSyncQueue.class);
        ErpNextConnectionRepository connectionRepository = mock(ErpNextConnectionRepository.class);
        ErpNextProductMappingRepository productMappingRepository = mock(ErpNextProductMappingRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        ErpNextTokenService tokenService = mock(ErpNextTokenService.class);
        ErpNextClient client = mock(ErpNextClient.class);
        ErpNextOrderMappingEntity mapping = ErpNextOrderMappingEntity.builder()
                .id(5L)
                .merchantId(10L)
                .connectionId(3L)
                .orderId(6L)
                .desiredAction(ErpNextOrderSyncAction.Fulfill)
                .build();
        ErpNextConnectionEntity connection = ErpNextConnectionEntity.builder()
                .id(3L)
                .baseUrl("https://merchant.example.com")
                .build();
        OrderEntity order = OrderEntity.builder().id(6L).merchantId(10L).orderStatus(OrderStatus.Completed).build();
        ErpNextSalesOrderResult salesOrder = new ErpNextSalesOrderResult("SAL-ORD-2026-00006", 1);

        when(queue.claimNext()).thenReturn(Optional.of(mapping), Optional.empty());
        when(connectionRepository.findById(3L)).thenReturn(Optional.of(connection));
        when(orderRepository.findDetailsByIdAndMerchantId(6L, 10L)).thenReturn(Optional.of(order));
        when(tokenService.validAccessToken(connection)).thenReturn("access-token");
        when(client.findSalesOrderByPlatformReference(
                java.net.URI.create("https://merchant.example.com"), "access-token", "PLATFORM-10-6"
        )).thenReturn(salesOrder);
        when(client.isSalesOrderFullyDelivered(
                java.net.URI.create("https://merchant.example.com"), "access-token", salesOrder.name()
        )).thenReturn(true);

        new ErpNextOrderSyncWorker(
                queue, connectionRepository, productMappingRepository, orderRepository, tokenService, client
        ).synchronizeQueuedOrders();

        verify(queue).markFulfilled(5L, salesOrder.name(), null);
    }

    @Test
    void storesTheDeliveryNoteNameBeforeSubmittingIt() {
        ErpNextOrderSyncQueue queue = mock(ErpNextOrderSyncQueue.class);
        ErpNextConnectionRepository connectionRepository = mock(ErpNextConnectionRepository.class);
        ErpNextProductMappingRepository productMappingRepository = mock(ErpNextProductMappingRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        ErpNextTokenService tokenService = mock(ErpNextTokenService.class);
        ErpNextClient client = mock(ErpNextClient.class);
        ErpNextOrderMappingEntity mapping = ErpNextOrderMappingEntity.builder()
                .id(8L)
                .merchantId(10L)
                .connectionId(3L)
                .orderId(7L)
                .desiredAction(ErpNextOrderSyncAction.Fulfill)
                .build();
        ErpNextConnectionEntity connection = ErpNextConnectionEntity.builder()
                .id(3L)
                .baseUrl("https://merchant.example.com")
                .build();
        OrderEntity order = OrderEntity.builder().id(7L).merchantId(10L).orderStatus(OrderStatus.Completed).build();
        ErpNextSalesOrderResult salesOrder = new ErpNextSalesOrderResult("SAL-ORD-2026-00007", 1);
        ErpNextSalesOrderResult draftDelivery = new ErpNextSalesOrderResult("MAT-DN-2026-00007", 0);
        ErpNextSalesOrderResult submittedDelivery = new ErpNextSalesOrderResult("MAT-DN-2026-00007", 1);
        java.net.URI site = java.net.URI.create("https://merchant.example.com");

        when(queue.claimNext()).thenReturn(Optional.of(mapping), Optional.empty());
        when(connectionRepository.findById(3L)).thenReturn(Optional.of(connection));
        when(orderRepository.findDetailsByIdAndMerchantId(7L, 10L)).thenReturn(Optional.of(order));
        when(tokenService.validAccessToken(connection)).thenReturn("access-token");
        when(client.findSalesOrderByPlatformReference(site, "access-token", "PLATFORM-10-7"))
                .thenReturn(salesOrder);
        when(client.isSalesOrderFullyDelivered(site, "access-token", salesOrder.name()))
                .thenReturn(false, true);
        when(client.createDeliveryNote(site, "access-token", salesOrder.name(), "PLATFORM-10-7"))
                .thenReturn(draftDelivery);
        when(client.refreshDraftDeliveryNoteFromSalesOrder(
                site, "access-token", draftDelivery.name(), salesOrder.name()
        )).thenReturn(draftDelivery);
        when(client.submitDeliveryNote(site, "access-token", draftDelivery.name()))
                .thenReturn(submittedDelivery);

        new ErpNextOrderSyncWorker(
                queue, connectionRepository, productMappingRepository, orderRepository, tokenService, client
        ).synchronizeQueuedOrders();

        verify(queue).markDeliveryNoteCreated(8L, draftDelivery.name());
        verify(client).ensureSalesOrderStockAvailable(site, "access-token", salesOrder.name());
        verify(client).refreshDraftDeliveryNoteFromSalesOrder(
                site, "access-token", draftDelivery.name(), salesOrder.name()
        );
        verify(queue).markFulfilled(8L, salesOrder.name(), submittedDelivery.name());
    }

    @Test
    void createsAndStoresInvoiceAndPaymentBeforeSubmittingThem() {
        ErpNextOrderSyncQueue queue = mock(ErpNextOrderSyncQueue.class);
        ErpNextConnectionRepository connectionRepository = mock(ErpNextConnectionRepository.class);
        ErpNextProductMappingRepository productMappingRepository = mock(ErpNextProductMappingRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        ErpNextTokenService tokenService = mock(ErpNextTokenService.class);
        ErpNextClient client = mock(ErpNextClient.class);
        ErpNextOrderMappingEntity mapping = ErpNextOrderMappingEntity.builder()
                .id(10L)
                .merchantId(10L)
                .connectionId(3L)
                .orderId(9L)
                .remoteDeliveryNoteName("MAT-DN-2026-00004")
                .desiredAction(ErpNextOrderSyncAction.FulfillAndInvoice)
                .build();
        ErpNextConnectionEntity connection = ErpNextConnectionEntity.builder()
                .id(3L)
                .baseUrl("https://merchant.example.com")
                .selectedPaymentMode("Cash")
                .selectedReceivingAccount("Cash - WLD")
                .selectedReceivingAccountCurrency("LYD")
                .build();
        OrderEntity order = OrderEntity.builder().id(9L).merchantId(10L).orderStatus(OrderStatus.Completed).build();
        ErpNextSalesOrderResult salesOrder = new ErpNextSalesOrderResult("SAL-ORD-2026-00009", 1);
        ErpNextSalesOrderResult delivery = new ErpNextSalesOrderResult("MAT-DN-2026-00004", 1);
        ErpNextSalesOrderResult draftInvoice = new ErpNextSalesOrderResult("ACC-SINV-2026-00003", 0);
        ErpNextSalesOrderResult submittedInvoice = new ErpNextSalesOrderResult("ACC-SINV-2026-00003", 1);
        ErpNextSalesOrderResult draftPayment = new ErpNextSalesOrderResult("ACC-PAY-2026-00003", 0);
        ErpNextSalesOrderResult submittedPayment = new ErpNextSalesOrderResult("ACC-PAY-2026-00003", 1);
        java.net.URI site = java.net.URI.create("https://merchant.example.com");

        when(queue.claimNext()).thenReturn(Optional.of(mapping), Optional.empty());
        when(connectionRepository.findById(3L)).thenReturn(Optional.of(connection));
        when(orderRepository.findDetailsByIdAndMerchantId(9L, 10L)).thenReturn(Optional.of(order));
        when(tokenService.validAccessToken(connection)).thenReturn("access-token");
        when(client.findSalesOrderByPlatformReference(site, "access-token", "PLATFORM-10-9"))
                .thenReturn(salesOrder);
        when(client.getDeliveryNote(site, "access-token", delivery.name())).thenReturn(delivery);
        when(client.isSalesOrderFullyDelivered(site, "access-token", salesOrder.name())).thenReturn(true);
        when(client.findSalesInvoiceByPlatformReference(site, "access-token", "PLATFORM-10-9"))
                .thenReturn(null);
        when(client.createSalesInvoice(
                site, "access-token", salesOrder.name(), delivery.name(), "PLATFORM-10-9"
        )).thenReturn(draftInvoice);
        when(client.submitSalesInvoice(site, "access-token", draftInvoice.name()))
                .thenReturn(submittedInvoice);
        when(client.isSalesOrderFullyBilled(site, "access-token", salesOrder.name())).thenReturn(true);
        when(client.isSalesInvoicePaid(site, "access-token", submittedInvoice.name())).thenReturn(false, true);
        when(client.findPaymentEntryByPlatformReference(
                site, "access-token", "PLATFORM-10-9", submittedInvoice.name()
        ))
                .thenReturn(null);
        when(client.createPaymentEntry(
                site,
                "access-token",
                submittedInvoice.name(),
                "Cash",
                "Cash - WLD",
                "LYD",
                "PLATFORM-10-9"
        )).thenReturn(draftPayment);
        when(client.submitPaymentEntry(site, "access-token", draftPayment.name())).thenReturn(submittedPayment);

        new ErpNextOrderSyncWorker(
                queue, connectionRepository, productMappingRepository, orderRepository, tokenService, client
        ).synchronizeQueuedOrders();

        verify(queue).markSalesInvoiceCreated(10L, draftInvoice.name());
        verify(queue).markPaymentEntryCreated(10L, draftPayment.name());
        verify(queue).markPaid(
                10L,
                salesOrder.name(),
                delivery.name(),
                submittedInvoice.name(),
                submittedPayment.name(),
                ErpNextOrderSyncAction.FulfillAndInvoice
        );
    }
}
