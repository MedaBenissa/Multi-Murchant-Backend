package com.platform.name.Buisness.Notification;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Notification.MerchantNotificationListResponse;
import com.platform.name.Domain.Notification.MerchantNotificationResponse;
import com.platform.name.Domain.Notification.MerchantNotificationType;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Notification.MerchantNotificationEntity;
import com.platform.name.Persistence.Entity.Notification.MerchantNotificationReadEntity;
import com.platform.name.Persistence.Entity.Notification.MerchantNotificationReadRepository;
import com.platform.name.Persistence.Entity.Notification.MerchantNotificationRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@RequiredArgsConstructor
@Service
public class MerchantNotificationService {
    private final MerchantNotificationRepository notificationRepository;
    private final MerchantNotificationReadRepository readRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;

    @Transactional(readOnly = true)
    public MerchantNotificationListResponse getNotifications(
            Long merchantId,
            String authProviderId,
            int limit
    ) {
        UserEntity user = requireMerchantUser(
                merchantId,
                authProviderId
        );

        if (limit < 1 || limit > 50) {
            throw new IllegalArgumentException(
                    "Notification limit must be between 1 and 50"
            );
        }

        List<MerchantNotificationEntity> notifications =
                notificationRepository
                        .findAllByMerchantIdOrderByCreatedAtDesc(
                                merchantId,
                                PageRequest.of(0, limit)
                        );

        List<Long> notificationIds = notifications.stream()
                .map(MerchantNotificationEntity::getId)
                .toList();

        Set<Long> readIds = notificationIds.isEmpty()
                ? Set.of()
                : new HashSet<>(
                        readRepository
                                .findAllByNotificationIdInAndUserId(
                                        notificationIds,
                                        user.getId()
                                )
                                .stream()
                                .map(
                                        MerchantNotificationReadEntity::
                                                getNotificationId
                                )
                                .toList()
                );

        List<MerchantNotificationResponse> responses =
                notifications.stream()
                        .map(notification ->
                                toResponse(
                                        notification,
                                        readIds.contains(
                                                notification.getId()
                                        )
                                )
                        )
                        .toList();

        return new MerchantNotificationListResponse(
                responses,
                readRepository.countUnread(
                        merchantId,
                        user.getId()
                )
        );
    }

    @Transactional
    public void markRead(
            Long merchantId,
            Long notificationId,
            String authProviderId
    ) {
        UserEntity user = requireMerchantUser(
                merchantId,
                authProviderId
        );

        MerchantNotificationEntity notification =
                notificationRepository
                        .findByIdAndMerchantId(
                                notificationId,
                                merchantId
                        )
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Notification not found"
                                )
                        );

        if (
                readRepository
                        .existsByNotificationIdAndUserId(
                                notification.getId(),
                                user.getId()
                        )
        ) {
            return;
        }

        readRepository.save(
                MerchantNotificationReadEntity.builder()
                        .notificationId(notification.getId())
                        .userId(user.getId())
                        .readAt(Instant.now())
                        .build()
        );
    }

    @Transactional
    public void markAllRead(
            Long merchantId,
            String authProviderId
    ) {
        UserEntity user = requireMerchantUser(
                merchantId,
                authProviderId
        );

        List<Long> notificationIds =
                notificationRepository
                        .findAllIdsByMerchantId(merchantId);

        if (notificationIds.isEmpty()) {
            return;
        }

        Set<Long> existing = new HashSet<>(
                readRepository
                        .findAllByNotificationIdInAndUserId(
                                notificationIds,
                                user.getId()
                        )
                        .stream()
                        .map(
                                MerchantNotificationReadEntity::
                                        getNotificationId
                        )
                        .toList()
        );

        Instant now = Instant.now();

        List<MerchantNotificationReadEntity> missing =
                notificationIds.stream()
                        .filter(id -> !existing.contains(id))
                        .map(id ->
                                MerchantNotificationReadEntity.builder()
                                        .notificationId(id)
                                        .userId(user.getId())
                                        .readAt(now)
                                        .build()
                        )
                        .toList();

        readRepository.saveAll(missing);
    }

    @Transactional
    public void orderReceived(OrderEntity order) {
        create(
                order,
                MerchantNotificationType.ORDER_RECEIVED,
                "order:" + order.getId() + ":received",
                null
        );
    }

    @Transactional
    public void orderStatusChanged(
            OrderEntity order,
            OrderStatus status
    ) {
        MerchantNotificationType type = switch (status) {
            case Confirmed -> MerchantNotificationType.ORDER_CONFIRMED;
            case Completed -> MerchantNotificationType.ORDER_COMPLETED;
            case Cancelled -> MerchantNotificationType.ORDER_CANCELLED;
            case Pending -> null;
        };

        if (type == null) {
            return;
        }

        create(
                order,
                type,
                "order:" + order.getId() + ":status:" + status.name(),
                null
        );
    }

    @Transactional
    public void paymentProofSubmitted(OrderEntity order) {
        create(
                order,
                MerchantNotificationType.PAYMENT_PROOF_SUBMITTED,
                "order:" + order.getId() + ":payment-proof:submitted",
                null
        );
    }

    @Transactional
    public void paymentStatusChanged(
            OrderEntity order,
            PaymentStatus status
    ) {
        MerchantNotificationType type = switch (status) {
            case Paid -> MerchantNotificationType.PAYMENT_PAID;
            case Failed -> MerchantNotificationType.PAYMENT_FAILED;
            case Refunded -> MerchantNotificationType.PAYMENT_REFUNDED;
            case Pending, AwaitingReview, Cancelled -> null;
        };

        if (type == null) {
            return;
        }

        create(
                order,
                type,
                "order:" + order.getId() + ":payment:" + status.name(),
                null
        );
    }

    @Transactional
    public void darbShipmentCreated(
            OrderEntity order,
            String remoteStatus
    ) {
        create(
                order,
                MerchantNotificationType.DARB_SHIPMENT_CREATED,
                "order:" + order.getId() + ":darb:created",
                normalizeRemoteStatus(remoteStatus)
        );
    }

    @Transactional
    public void darbShipmentFailed(OrderEntity order) {
        create(
                order,
                MerchantNotificationType.DARB_SHIPMENT_FAILED,
                "order:" + order.getId() + ":darb:failed",
                "failed"
        );
    }

    @Transactional
    public void darbStatusChanged(
            OrderEntity order,
            String remoteStatus
    ) {
        String normalized = normalizeRemoteStatus(remoteStatus);

        if (normalized == null) {
            return;
        }

        boolean cancelled =
                normalized.equals("cancelled") ||
                normalized.equals("cancel-confirmed") ||
                normalized.equals("deleted");

        create(
                order,
                cancelled
                        ? MerchantNotificationType.DARB_SHIPMENT_CANCELLED
                        : MerchantNotificationType.DARB_SHIPMENT_STATUS_UPDATED,
                "order:" + order.getId() + ":darb:status:" + normalized,
                normalized
        );
    }

    private void create(
            OrderEntity order,
            MerchantNotificationType type,
            String dedupeKey,
            String remoteStatus
    ) {
        if (
                order == null ||
                order.getId() == null ||
                order.getMerchantId() == null ||
                notificationRepository
                        .existsByMerchantIdAndDedupeKey(
                                order.getMerchantId(),
                                dedupeKey
                        )
        ) {
            return;
        }

        MerchantNotificationEntity notification =
                MerchantNotificationEntity.builder()
                        .merchantId(order.getMerchantId())
                        .type(type)
                        .orderId(order.getId())
                        .customerName(trim(order.getCustomerName(), 255))
                        .amount(money(order.getTotalAmount()))
                        .orderStatus(
                                order.getOrderStatus() == null
                                        ? null
                                        : order.getOrderStatus().name()
                        )
                        .paymentStatus(
                                order.getPaymentStatus() == null
                                        ? null
                                        : order.getPaymentStatus().name()
                        )
                        .remoteStatus(trim(remoteStatus, 100))
                        .dedupeKey(dedupeKey)
                        .createdAt(Instant.now())
                        .build();

        try {
            notificationRepository.save(notification);
        } catch (DataIntegrityViolationException ignored) {
            /* A concurrent request created the same idempotent event. */
        }
    }

    private MerchantNotificationResponse toResponse(
            MerchantNotificationEntity entity,
            boolean read
    ) {
        return new MerchantNotificationResponse(
                entity.getId(),
                entity.getType(),
                entity.getOrderId(),
                entity.getCustomerName(),
                entity.getAmount(),
                entity.getOrderStatus(),
                entity.getPaymentStatus(),
                entity.getRemoteStatus(),
                entity.getCreatedAt(),
                read
        );
    }

    private UserEntity requireMerchantUser(
            Long merchantId,
            String authProviderId
    ) {
        UserEntity user = userRepository
                .findByAuthProviderId(authProviderId)
                .orElseThrow(() ->
                        new UserNotFoundException(
                                "User not found"
                        )
                );

        boolean hasAccess = membershipRepository
                .existsByUserIdAndMerchantIdAndStatus(
                        user.getId(),
                        merchantId,
                        MembershipStatus.Active
                );

        if (!hasAccess) {
            throw new MerchantAccessDeniedException(
                    "You do not have access to this merchant"
            );
        }

        return user;
    }

    private String normalizeRemoteStatus(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value
                .trim()
                .toLowerCase(Locale.ROOT)
                .replace('_', '-')
                .replace(' ', '-');
    }

    private BigDecimal money(BigDecimal value) {
        return value == null
                ? BigDecimal.ZERO.setScale(2)
                : value;
    }

    private String trim(String value, int maximumLength) {
        if (value == null) {
            return null;
        }

        String normalized = value.trim();

        if (normalized.length() <= maximumLength) {
            return normalized;
        }

        return normalized.substring(0, maximumLength);
    }
}
