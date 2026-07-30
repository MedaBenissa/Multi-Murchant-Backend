package com.platform.name.Buisness.Order;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Order.OrderNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderRR.CreateOrderItemRequest;
import com.platform.name.Domain.Order.OrderRR.CreateOrderRequest;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Service
public class OrderService {

    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;

    @Transactional
    public Order createOrder(Long merchantId, String authProviderId, CreateOrderRequest request) {
        validateMerchantAccess(merchantId, authProviderId);

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new IllegalArgumentException("The order must contain at least one product");
        }

        Map<Long, Integer> requestedQuantities = combineDuplicateProducts(request.getItems());

        Collection<Long> productIds = requestedQuantities.keySet();

        List<ProductEntity> products = productRepository.findAllByMerchantIdAndIdInForUpdate(merchantId, productIds);

        validateAllProductsExist(productIds, products);

        Map<Long, ProductEntity> productsById =
                products.stream().collect(
                        Collectors.toMap(
                                ProductEntity::getId,
                                Function.identity()
                        )
                        );

        OrderEntity order = OrderEntity.builder()
                        .merchantId(merchantId)
                        .customerName(request.getCustomerName())
                        .customerEmail(request.getCustomerEmail())
                        .customerPhone(request.getCustomerPhone())
                        .orderStatus(OrderStatus.Pending)
                        .paymentStatus(PaymentStatus.Pending)
                        .subtotal(ZERO_MONEY)
                        .shippingAmount(ZERO_MONEY)
                        .totalAmount(ZERO_MONEY)
                        .build();

        BigDecimal subtotal = ZERO_MONEY;

        for (Map.Entry<Long, Integer> entry : requestedQuantities.entrySet()) {
            ProductEntity product = productsById.get(entry.getKey());

            int quantity = entry.getValue();

            validateProductForOrder(product, quantity);

            product.setStockQuantity(product.getStockQuantity() - quantity);

            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(quantity))
                            .setScale(
                                    2,
                                    RoundingMode.HALF_UP
                            );

            OrderItemEntity orderItem = OrderItemEntity.builder()
                            .productId(product.getId())
                            .productName(product.getName())
                            .quantity(quantity)
                            .unitPrice(product.getPrice())
                            .unitCost(product.getUnitCost())
                            .lineTotal(lineTotal)
                            .build();

            order.addItem(orderItem);

            subtotal = subtotal.add(lineTotal);
        }

        subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);

        order.setSubtotal(subtotal);
        order.setShippingAmount(ZERO_MONEY);
        order.setTotalAmount(subtotal);

        OrderEntity savedOrder = orderRepository.save(order);

        return OrderConverter.converToOrder(savedOrder);
    }

    @Transactional(readOnly = true)
    public Page<Order> getOrders(Long merchantId, String authProviderId, int page, int size) {
        validateMerchantAccess(merchantId, authProviderId);

        if (page < 0) {
            throw new IllegalArgumentException("Page cannot be negative");
        }

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        Pageable pageable = PageRequest.of(page, size);

        return orderRepository.findAllByMerchantIdOrderByCreatedAtDesc(merchantId, pageable).map(OrderConverter::convertToOrderSummary);
    }

    @Transactional(readOnly = true)
    public Order getOrder(Long merchantId, Long orderId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        OrderEntity orderEntity = orderRepository.findDetailsByIdAndMerchantId(orderId, merchantId)
                        .orElseThrow(() ->
                                new OrderNotFoundException("Order not found")
                        );

        return OrderConverter.converToOrder(orderEntity);
    }

    @Transactional
    public Order cancelOrder(Long merchantId, Long orderId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        OrderEntity order = getOrderForUpdate(merchantId, orderId);

        if (order.getOrderStatus() == OrderStatus.Cancelled) {
            if (order.getPaymentStatus() != PaymentStatus.Refunded && order.getPaymentStatus() != PaymentStatus.Cancelled) {
                if (order.getPaymentStatus() == PaymentStatus.Paid) {
                    throw new IllegalStateException("A paid order must be refunded instead of cancelled");
                }

                order.setPaymentStatus(PaymentStatus.Cancelled);
            }

            return OrderConverter.converToOrder(order);
        }

        if (order.getOrderStatus() == OrderStatus.Completed) {
            throw new IllegalStateException("A completed order cannot be cancelled directly");
        }

        if (order.getPaymentStatus() == PaymentStatus.Paid) {
            throw new IllegalStateException("A paid order must be refunded instead of cancelled");
        }

        cancelOrderAndRestoreStock(order, merchantId);

        if (order.getPaymentStatus() != PaymentStatus.Refunded) {
            order.setPaymentStatus(PaymentStatus.Cancelled);
        }

        return OrderConverter.converToOrder(order);
    }

    @Transactional
    public Order updateOrderStatus(Long merchantId, Long orderId, String authProviderId, OrderStatus newStatus) {
        validateMerchantAccess(merchantId, authProviderId);

        if (newStatus == null) {
            throw new IllegalArgumentException("Order status is required");
        }

        if (newStatus == OrderStatus.Cancelled) {
            throw new IllegalArgumentException("Use the cancel order endpoint to cancel an order");
        }

        OrderEntity order = getOrderForUpdate(merchantId, orderId);

        validateOrderStatusTransition(order.getOrderStatus(), newStatus);

        order.setOrderStatus(newStatus);

        return OrderConverter.converToOrder(order);
    }

    @Transactional
    public Order updatePaymentStatus(Long merchantId, Long orderId, String authProviderId, PaymentStatus newStatus) {
        validateMerchantAccess(merchantId, authProviderId);

        if (newStatus == null) {
            throw new IllegalArgumentException("Payment status is required");
        }

        if (newStatus == PaymentStatus.Cancelled) {
            throw new IllegalArgumentException("Use the cancel order endpoint to cancel a payment");
        }

        OrderEntity order = getOrderForUpdate(merchantId, orderId);

        if (newStatus == PaymentStatus.Paid && order.getPaymentStatus() != PaymentStatus.Paid) {
            order.setPaidAt(Instant.now());
        }

        if (order.getPaymentStatus() == newStatus) {
            return OrderConverter.converToOrder(order);
        }

        if (order.getOrderStatus() == OrderStatus.Cancelled && newStatus != PaymentStatus.Refunded) {
            throw new IllegalStateException("Payment status cannot be changed for a cancelled order");
        }

        validatePaymentStatusTransition(
                order.getPaymentStatus(),
                newStatus
        );

        if (newStatus == PaymentStatus.Refunded) {
            cancelOrderAndRestoreStock(order, merchantId);

            order.setPaymentStatus(PaymentStatus.Refunded);

            return OrderConverter.converToOrder(order);
        }

        order.setPaymentStatus(newStatus);

        return OrderConverter.converToOrder(
                order
        );
    }

    private OrderEntity getOrderForUpdate(
            Long merchantId,
            Long orderId
    ) {
        return orderRepository
                .findDetailsByIdAndMerchantIdForUpdate(
                        orderId,
                        merchantId
                )
                .orElseThrow(() ->
                        new OrderNotFoundException(
                                "Order not found"
                        )
                );
    }

    /**
     * Restores inventory and marks the order
     * cancelled exactly once.
     */
    private void cancelOrderAndRestoreStock(
            OrderEntity order,
            Long merchantId
    ) {
        if (
                order.getOrderStatus() ==
                        OrderStatus.Cancelled
        ) {
            return;
        }

        Set<Long> productIds =
                order.getItems()
                        .stream()
                        .map(
                                OrderItemEntity::getProductId
                        )
                        .collect(
                                Collectors.toSet()
                        );

        List<ProductEntity> products =
                productRepository
                        .findAllByMerchantIdAndIdInForUpdate(
                                merchantId,
                                productIds
                        );

        validateAllProductsExist(
                productIds,
                products
        );

        Map<Long, ProductEntity> productsById =
                products.stream()
                        .collect(
                                Collectors.toMap(
                                        ProductEntity::getId,
                                        Function.identity()
                                )
                        );

        for (
                OrderItemEntity item
                : order.getItems()
        ) {
            ProductEntity product =
                    productsById.get(
                            item.getProductId()
                    );

            product.setStockQuantity(
                    product.getStockQuantity()
                            + item.getQuantity()
            );
        }

        order.setOrderStatus(
                OrderStatus.Cancelled
        );
    }

    private void validateOrderStatusTransition(
            OrderStatus currentStatus,
            OrderStatus newStatus
    ) {
        if (currentStatus == newStatus) {
            return;
        }

        boolean validTransition =
                switch (currentStatus) {
                    case Pending ->
                            newStatus ==
                                    OrderStatus.Confirmed;

                    case Confirmed ->
                            newStatus ==
                                    OrderStatus.Completed;

                    case Completed, Cancelled ->
                            false;
                };

        if (!validTransition) {
            throw new IllegalStateException(
                    "Cannot change order status from "
                            + currentStatus
                            + " to "
                            + newStatus
            );
        }
    }

    private void validatePaymentStatusTransition(
            PaymentStatus currentStatus,
            PaymentStatus newStatus
    ) {
        if (currentStatus == newStatus) {
            return;
        }

        boolean validTransition =
                switch (currentStatus) {
                    case Pending ->
                            newStatus ==
                                    PaymentStatus.Paid
                                    ||
                                    newStatus ==
                                            PaymentStatus.Failed;

                    case Failed ->
                            newStatus ==
                                    PaymentStatus.Pending
                                    ||
                                    newStatus ==
                                            PaymentStatus.Paid;

                    case Paid ->
                            newStatus ==
                                    PaymentStatus.Refunded;

                    case Refunded, Cancelled ->
                            false;
                };

        if (!validTransition) {
            throw new IllegalStateException(
                    "Cannot change payment status from "
                            + currentStatus
                            + " to "
                            + newStatus
            );
        }
    }

    private void validateMerchantAccess(
            Long merchantId,
            String authProviderId
    ) {
        UserEntity user =
                userRepository
                        .findByAuthProviderId(
                                authProviderId
                        )
                        .orElseThrow(() ->
                                new UserNotFoundException(
                                        "User not found"
                                )
                        );

        boolean hasMerchantAccess =
                membershipRepository
                        .existsByUserIdAndMerchantIdAndStatus(
                                user.getId(),
                                merchantId,
                                MembershipStatus.Active
                        );

        if (!hasMerchantAccess) {
            throw new MerchantAccessDeniedException(
                    "You do not have access to this merchant"
            );
        }
    }

    private Map<Long, Integer> combineDuplicateProducts(
            List<CreateOrderItemRequest> items
    ) {
        Map<Long, Integer> quantities =
                new LinkedHashMap<>();

        for (
                CreateOrderItemRequest item
                : items
        ) {
            if (item.getProductId() == null) {
                throw new IllegalArgumentException(
                        "Product ID is required"
                );
            }

            if (item.getQuantity() <= 0) {
                throw new IllegalArgumentException(
                        "Product quantity must be greater than zero"
                );
            }

            quantities.merge(
                    item.getProductId(),
                    item.getQuantity(),
                    Math::addExact
            );
        }

        return quantities;
    }

    private void validateAllProductsExist(
            Collection<Long> requestedIds,
            List<ProductEntity> products
    ) {
        Set<Long> foundIds =
                products.stream()
                        .map(
                                ProductEntity::getId
                        )
                        .collect(
                                Collectors.toSet()
                        );

        Long missingProductId =
                requestedIds.stream()
                        .filter(
                                productId ->
                                        !foundIds.contains(
                                                productId
                                        )
                        )
                        .findFirst()
                        .orElse(null);

        if (missingProductId != null) {
            throw new IllegalArgumentException(
                    "Product not found: "
                            + missingProductId
            );
        }
    }

    private void validateProductForOrder(
            ProductEntity product,
            int requestedQuantity
    ) {
        if (
                product.getProductStatus() !=
                        ProductStatus.Active
        ) {
            throw new IllegalStateException(
                    "Product is not active: "
                            + product.getName()
            );
        }

        if (
                product.getStockQuantity() <
                        requestedQuantity
        ) {
            throw new IllegalStateException(
                    "Insufficient stock for product: "
                            + product.getName()
            );
        }
    }
}