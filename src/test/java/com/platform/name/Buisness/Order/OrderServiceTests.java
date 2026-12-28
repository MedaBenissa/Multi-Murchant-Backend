package com.platform.name.Buisness.Order;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Order.OrderNotFoundException;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTests {
    @Mock OrderRepository orders;
    @Mock com.platform.name.Persistence.Entity.Payment.OrderPaymentProofRepository proofs;

    @Test
    void uploadedBankProofProtectsOverdueOrderFromExpiry() {
        var order = OrderEntity.builder().id(70L).merchantId(2L).createdAt(Instant.EPOCH)
                .paymentMethod(PaymentMethod.BankTransfer).paymentStatus(PaymentStatus.AwaitingReview).build();
        when(orders.findByIdForUpdate(70L)).thenReturn(Optional.of(order));
        when(proofs.existsByOrderIdAndMerchantId(70L,2L)).thenReturn(true);
        service.expireUnpaidBankTransferOrder(70L,Instant.now());
        assertEquals(PaymentStatus.AwaitingReview,order.getPaymentStatus());
        verify(proofs).existsByOrderIdAndMerchantId(70L,2L);
    }
    @Mock UserRepository users;
    @Mock MembershipRepository memberships;
    @InjectMocks OrderService service;

    @Test
    void nonMemberCannotProbeOrderExistence() {
        when(users.findByAuthProviderId("buyer")).thenReturn(Optional.of(UserEntity.builder().id(9L).build()));

        assertThrows(MerchantAccessDeniedException.class, () -> service.getOrder(2L, 70L, "buyer"));

        verify(memberships).existsByUserIdAndMerchantIdAndStatus(9L, 2L, MembershipStatus.Active);
        verifyNoInteractions(orders);
    }

    @Test
    void activeMemberCannotReadAnOrderFromAnotherShop() {
        when(users.findByAuthProviderId("owner")).thenReturn(Optional.of(UserEntity.builder().id(9L).build()));
        when(memberships.existsByUserIdAndMerchantIdAndStatus(9L, 2L, MembershipStatus.Active)).thenReturn(true);
        when(orders.findDetailsByIdAndMerchantId(70L, 2L)).thenReturn(Optional.empty());

        assertThrows(OrderNotFoundException.class, () -> service.getOrder(2L, 70L, "owner"));
        verify(orders).findDetailsByIdAndMerchantId(70L, 2L);
        verifyNoMoreInteractions(orders);
    }

    @Test
    void expiryRechecksPaymentAfterTakingTheLock() {
        Instant cutoff = Instant.parse("2026-01-10T00:00:00Z");
        OrderEntity paid = new OrderEntity();
        paid.setPaymentMethod(PaymentMethod.BankTransfer);
        paid.setPaymentStatus(PaymentStatus.Paid);
        paid.setCreatedAt(cutoff.minusSeconds(1));
        when(orders.findByIdForUpdate(70L)).thenReturn(Optional.of(paid));

        service.expireUnpaidBankTransferOrder(70L, cutoff);

        assertEquals(PaymentStatus.Paid, paid.getPaymentStatus());
        verify(orders).findByIdForUpdate(70L);
        verifyNoMoreInteractions(orders);
    }
}
