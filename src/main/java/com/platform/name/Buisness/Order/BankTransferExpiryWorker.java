package com.platform.name.Buisness.Order;

import com.platform.name.Config.Order.BankTransferExpiryProperties;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@RequiredArgsConstructor
public class BankTransferExpiryWorker {
    private final BankTransferExpiryProperties properties;
    private final OrderRepository orderRepository;
    private final OrderService orderService;

    @Scheduled(fixedDelayString = "${platform.orders.bank-transfer-expiry.scan-interval:PT15M}")
    public void expireUnpaidOrders() {
        if (!properties.isEnabled() || properties.getAfter() == null || properties.getAfter().isNegative()
                || properties.getAfter().isZero()) return;
        Instant cutoff = Instant.now().minus(properties.getAfter());
        int batchSize = Math.min(Math.max(properties.getBatchSize(), 1), 250);
        orderRepository.findUnpaidBankTransferIdsBefore(cutoff, PageRequest.of(0, batchSize))
                .forEach(orderId -> orderService.expireUnpaidBankTransferOrder(orderId, cutoff));
    }
}
