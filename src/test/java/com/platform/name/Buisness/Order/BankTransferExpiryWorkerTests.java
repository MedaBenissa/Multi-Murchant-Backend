package com.platform.name.Buisness.Order;

import com.platform.name.Config.Order.BankTransferExpiryProperties;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BankTransferExpiryWorkerTests {
    private final BankTransferExpiryProperties settings = new BankTransferExpiryProperties();
    private final OrderRepository orders = mock(OrderRepository.class);
    private final OrderService service = mock(OrderService.class);
    private final BankTransferExpiryWorker worker = new BankTransferExpiryWorker(settings, orders, service);

    @Test
    void disabledOrUnsafeExpiryDoesNotTouchOrders() {
        settings.setEnabled(false);
        worker.expireUnpaidOrders();
        settings.setEnabled(true);
        settings.setAfter(Duration.ZERO);
        worker.expireUnpaidOrders();
        settings.setAfter(Duration.ofSeconds(-1));
        worker.expireUnpaidOrders();
        verifyNoInteractions(orders, service);
    }

    @Test
    void boundsBatchSizeAndUsesOneCutoffForTheEntireBatch() {
        settings.setBatchSize(10000);
        settings.setAfter(Duration.ofHours(12));
        var cutoff = ArgumentCaptor.forClass(Instant.class);
        when(orders.findUnpaidBankTransferIdsBefore(any(), eq(PageRequest.of(0, 250))))
                .thenReturn(List.of(15L, 16L));

        Instant earliest = Instant.now().minus(settings.getAfter());
        worker.expireUnpaidOrders();
        Instant latest = Instant.now().minus(settings.getAfter());

        verify(orders).findUnpaidBankTransferIdsBefore(cutoff.capture(), eq(PageRequest.of(0, 250)));
        assertFalse(cutoff.getValue().isBefore(earliest));
        assertFalse(cutoff.getValue().isAfter(latest));
        verify(service).expireUnpaidBankTransferOrder(15L, cutoff.getValue());
        verify(service).expireUnpaidBankTransferOrder(16L, cutoff.getValue());
        verifyNoMoreInteractions(service);
    }
}
