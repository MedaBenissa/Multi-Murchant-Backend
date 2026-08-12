package com.platform.name.Buisness.Payment;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Order.OrderNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Buisness.Notification.MerchantNotificationService;
import com.platform.name.Buisness.Order.OrderConverter;
import com.platform.name.Buisness.ProductService.Digital.DigitalOrderFulfillmentService;
import com.platform.name.Buisness.Order.CustomerDeliveryEmailService;
import com.platform.name.Buisness.Order.OrderAccessLinkService;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentRepository;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipEntity;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.Payment.OrderPaymentProofEntity;
import com.platform.name.Persistence.Entity.Payment.OrderPaymentProofRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import com.platform.name.Integration.ErpNext.ErpNextOrderSyncQueue;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class OrderPaymentService {
    private static final Logger log = LoggerFactory.getLogger(OrderPaymentService.class);
    private final OrderRepository orderRepository;
    private final OrderPaymentProofRepository proofRepository;
    private final DarbAssabilShipmentRepository shipmentRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final MerchantNotificationService notificationService;
    private final ErpNextOrderSyncQueue erpNextOrderSyncQueue;
    private final DigitalOrderFulfillmentService digitalOrderFulfillmentService;
    private final PaymentProofService paymentProofService;
    private final MerchantRepository merchantRepository;
    private final CustomerDeliveryEmailService customerDeliveryEmailService;
    private final OrderAccessLinkService orderAccessLinkService;

    @Transactional(readOnly = true)
    public PaymentProofFile getPaymentProof(
            Long merchantId,
            Long orderId,
            String authProviderId
    ) {
        requireReviewer(merchantId, authProviderId);
        requireOrder(merchantId, orderId);
        OrderPaymentProofEntity proof = proofRepository
                .findByOrderIdAndMerchantId(orderId, merchantId)
                .orElseThrow(() -> new OrderNotFoundException("Payment proof not found"));

        return new PaymentProofFile(
                proof.getOriginalFileName(),
                proof.getContentType(),
                proof.getFileSize(),
                paymentProofService.loadProofBytes(proof)
        );
    }

    @Transactional
    public Order approveBankTransfer(
            Long merchantId,
            Long orderId,
            String authProviderId
    ) {
        Reviewer reviewer = requireReviewer(merchantId, authProviderId);
        OrderEntity order = lockedOrder(merchantId, orderId);
        requireBankTransfer(order);
        OrderPaymentProofEntity proof = proofRepository
                .findByOrderIdAndMerchantId(orderId, merchantId)
                .orElse(null);

        if (proof == null) {
            throw new IllegalStateException(
                    "Bank transfer orders require a payment proof before approval"
            );
        }

        if (order.getPaymentStatus() == PaymentStatus.Paid) {
            digitalOrderFulfillmentService.fulfillPaidOrder(order);
            if (proof != null) {
                attachProof(order, proof);
            }
            return OrderConverter.converToOrder(order);
        }
        if (order.getOrderStatus() == OrderStatus.Cancelled) {
            throw new IllegalStateException("A cancelled order cannot have its payment approved");
        }
        if (order.getPaymentStatus() != PaymentStatus.AwaitingReview
                && order.getPaymentStatus() != PaymentStatus.Failed) {
            throw new IllegalStateException("This bank transfer is not awaiting review");
        }

        order.setPaymentStatus(PaymentStatus.Paid);
        order.setPaidAt(Instant.now());
        if (proof != null) {
            proof.setReviewedAt(Instant.now());
            proof.setReviewedByUserId(reviewer.userId());
            proofRepository.save(proof);
        }
        notificationService.paymentStatusChanged(order, PaymentStatus.Paid);
        OrderStatus statusBeforeFulfillment = order.getOrderStatus();
        digitalOrderFulfillmentService.fulfillPaidOrder(order);
        sendPaymentStatusEmail(order, PaymentStatus.Paid);
        if (statusBeforeFulfillment != OrderStatus.Completed && order.getOrderStatus() == OrderStatus.Completed) {
            sendOrderStatusEmail(order, OrderStatus.Completed);
        }
        erpNextOrderSyncQueue.enqueueInvoice(order);
        if (proof != null) {
            attachProof(order, proof);
        }
        return OrderConverter.converToOrder(order);
    }

    @Transactional
    public Order rejectBankTransfer(
            Long merchantId,
            Long orderId,
            String authProviderId
    ) {
        Reviewer reviewer = requireReviewer(merchantId, authProviderId);
        OrderEntity order = lockedOrder(merchantId, orderId);
        requireBankTransfer(order);
        OrderPaymentProofEntity proof = proofRepository
                .findByOrderIdAndMerchantId(orderId, merchantId)
                .orElse(null);

        if (order.getPaymentStatus() == PaymentStatus.Failed) {
            if (proof != null) {
                attachProof(order, proof);
            }
            return OrderConverter.converToOrder(order);
        }
        if (order.getPaymentStatus() != PaymentStatus.AwaitingReview) {
            throw new IllegalStateException("Only a bank transfer awaiting review can be rejected");
        }

        order.setPaymentStatus(PaymentStatus.Failed);
        if (proof != null) {
            proof.setReviewedAt(Instant.now());
            proof.setReviewedByUserId(reviewer.userId());
            proofRepository.save(proof);
        }
        notificationService.paymentStatusChanged(order, PaymentStatus.Failed);
        sendPaymentStatusEmail(order, PaymentStatus.Failed);
        if (proof != null) {
            attachProof(order, proof);
        }
        return OrderConverter.converToOrder(order);
    }

    private OrderEntity lockedOrder(Long merchantId, Long orderId) {
        OrderEntity order = orderRepository
                .findDetailsByIdAndMerchantIdForUpdate(orderId, merchantId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));
        order.getItems().size();
        order.setDarbAssabilShipment(shipmentRepository.findByOrder_Id(orderId).orElse(null));
        return order;
    }

    private OrderEntity requireOrder(Long merchantId, Long orderId) {
        return orderRepository.findById(orderId)
                .filter(order -> merchantId.equals(order.getMerchantId()))
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));
    }

    private void requireBankTransfer(OrderEntity order) {
        if (order.getPaymentMethod() != PaymentMethod.BankTransfer) {
            throw new IllegalStateException("This order was not paid by bank transfer");
        }
    }

    private Reviewer requireReviewer(Long merchantId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));
        MembershipEntity membership = membershipRepository
                .findByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active)
                .orElseThrow(() -> new MerchantAccessDeniedException("You do not have access to this merchant"));

        if (membership.getRole() == MerchantRole.Employee) {
            throw new MerchantAccessDeniedException("Employees cannot review bank transfer proofs");
        }
        return new Reviewer(user.getId());
    }

    private void attachProof(OrderEntity order, OrderPaymentProofEntity proof) {
        order.setPaymentProofAvailable(true);
        order.setPaymentProofFileName(proof.getOriginalFileName());
        order.setPaymentProofContentType(proof.getContentType());
        order.setPaymentProofFileSize(proof.getFileSize());
        order.setPaymentProofUploadedAt(proof.getUploadedAt());
        order.setPaymentProofReviewedAt(proof.getReviewedAt());
    }

    private void sendPaymentStatusEmail(OrderEntity order, PaymentStatus status) {
        try {
            var merchant = merchantRepository.findById(order.getMerchantId())
                    .orElseThrow(() -> new IllegalStateException("Merchant not found"));
            customerDeliveryEmailService.sendPaymentStatusUpdate(
                    order, merchant.getName(), merchant.getSlug(), orderAccessLinkService.issue(order), status
            );
        } catch (RuntimeException exception) {
            log.warn("A customer payment-status email could not be delivered");
        }
    }

    private void sendOrderStatusEmail(OrderEntity order, OrderStatus status) {
        try {
            var merchant = merchantRepository.findById(order.getMerchantId())
                    .orElseThrow(() -> new IllegalStateException("Merchant not found"));
            customerDeliveryEmailService.sendOrderStatusUpdate(
                    order, merchant.getName(), merchant.getSlug(), orderAccessLinkService.issue(order), status
            );
        } catch (RuntimeException exception) {
            log.warn("A customer order-status email could not be delivered");
        }
    }

    private record Reviewer(Long userId) {
    }

    public record PaymentProofFile(
            String fileName,
            String contentType,
            Long fileSize,
            byte[] bytes
    ) {
    }
}
