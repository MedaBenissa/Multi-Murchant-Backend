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
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ErpNextOrderSyncQueueTests {
    @Mock ErpNextConnectionRepository connectionRepository;
    @Mock ErpNextOrderMappingRepository orderMappingRepository;
    @Mock ErpNextProductMappingRepository productMappingRepository;

    @Test
    void doesNotQueueAnOrderContainingProductsThatAreNotMappedToErpNext() {
        ErpNextOrderSyncQueue queue = queue();
        OrderEntity order = OrderEntity.builder()
                .id(42L)
                .merchantId(7L)
                .items(List.of(OrderItemEntity.builder().productId(11L).build()))
                .build();
        when(connectionRepository.findByMerchantId(7L)).thenReturn(Optional.of(
                ErpNextConnectionEntity.builder().id(3L).status(ErpNextConnectionStatus.Connected).build()
        ));
        when(productMappingRepository.findAllByMerchantIdAndProductIdIn(7L, List.of(11L)))
                .thenReturn(List.of());

        queue.enqueueCreate(order);

        verify(orderMappingRepository, never()).save(any());
    }

    @Test
    void completingCreateDoesNotOverwriteANewerFulfillmentRequest() {
        ErpNextOrderSyncQueue queue = queue();
        ErpNextOrderMappingEntity mapping = ErpNextOrderMappingEntity.builder()
                .id(9L)
                .desiredAction(ErpNextOrderSyncAction.Fulfill)
                .syncStatus(ErpNextOrderSyncStatus.Processing)
                .nextAttemptAt(Instant.now())
                .build();
        when(orderMappingRepository.findById(9L)).thenReturn(Optional.of(mapping));

        queue.markSynced(9L, "SAL-ORD-0001", ErpNextOrderSyncAction.Create);

        assertThat(mapping.getSyncStatus()).isEqualTo(ErpNextOrderSyncStatus.Pending);
        assertThat(mapping.getRemoteSalesOrderName()).isEqualTo("SAL-ORD-0001");
    }

    @Test
    void paidCompletedOrderQueuesFulfillmentAndInvoiceTogether() {
        ErpNextOrderSyncQueue queue = queue();
        OrderEntity order = OrderEntity.builder()
                .id(42L)
                .merchantId(7L)
                .orderStatus(OrderStatus.Completed)
                .paymentStatus(PaymentStatus.Paid)
                .build();
        ErpNextOrderMappingEntity mapping = ErpNextOrderMappingEntity.builder()
                .id(9L)
                .desiredAction(ErpNextOrderSyncAction.Fulfill)
                .syncStatus(ErpNextOrderSyncStatus.Synced)
                .nextAttemptAt(Instant.now())
                .build();
        when(orderMappingRepository.findByMerchantIdAndOrderId(7L, 42L))
                .thenReturn(Optional.of(mapping));

        queue.enqueueInvoice(order);

        assertThat(mapping.getDesiredAction()).isEqualTo(ErpNextOrderSyncAction.FulfillAndInvoice);
        assertThat(mapping.getSyncStatus()).isEqualTo(ErpNextOrderSyncStatus.Pending);
        verify(orderMappingRepository).save(mapping);
    }

    private ErpNextOrderSyncQueue queue() {
        return new ErpNextOrderSyncQueue(
                connectionRepository,
                orderMappingRepository,
                productMappingRepository
        );
    }
}
