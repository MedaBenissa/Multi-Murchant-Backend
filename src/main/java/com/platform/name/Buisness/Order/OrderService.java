package com.platform.name.Buisness.Order;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Order.OrderNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Buisness.Notification.MerchantNotificationService;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentCreationStatus;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilShippingQuoteResponse;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderPublicRR.PublicCreateOrderRequest;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderResponse;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Domain.Store.StorefrontStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantEntity;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;
import com.platform.name.Integration.ErpNext.ErpNextOrderSyncQueue;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilCheckoutService;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilCheckoutService.ValidatedDestination;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.platform.name.Buisness.Customer.CustomerService;
import com.platform.name.Persistence.Entity.Customer.CustomerEntity;
import org.springframework.web.server.ResponseStatusException;


import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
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
    private final CustomerService customerService;
    private final MerchantRepository merchantRepository;
    private final StorefrontRepository storefrontRepository;
    private final ErpNextOrderSyncQueue erpNextOrderSyncQueue;
    private final DarbAssabilCheckoutService darbAssabilCheckoutService;
    private final DarbAssabilShipmentRepository darbAssabilShipmentRepository;
    private final MerchantNotificationService notificationService;

    @Transactional
    public PublicOrderResponse createOrder(String merchantSlug, PublicCreateOrderRequest request) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);

        validateRequest(request);

        ValidatedDestination destination = darbAssabilCheckoutService.validateDestination(
                merchant.getId(),
                request
        );

        Map<Long, Integer> requestedQuantities = combineDuplicateProducts(request.items());

        Collection<Long> productIds = requestedQuantities.keySet();

        BigDecimal providerShippingAmount = ZERO_MONEY;
        BigDecimal customerShippingAmount = ZERO_MONEY;
        String shippingServiceId = null;
        String shippingPaymentBy = null;
        String shippingCurrency = null;
        Instant shippingQuotedAt = null;
        if (destination != null) {
            List<ProductEntity> quoteProducts = productRepository.findAllByMerchantIdAndIdIn(
                    merchant.getId(),
                    productIds
            );
            validateAllProductsExist(productIds, quoteProducts);
            for (Map.Entry<Long, Integer> entry : requestedQuantities.entrySet()) {
                ProductEntity product = quoteProducts.stream()
                        .filter(candidate -> candidate.getId().equals(entry.getKey()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Product not found"));
                validateProductForOrder(product, entry.getValue());
            }

            DarbAssabilShippingQuoteResponse shippingQuote = darbAssabilCheckoutService.quoteForOrder(
                    merchant,
                    destination,
                    requestedQuantities,
                    quoteProducts
            );
            shippingServiceId = shippingQuote.serviceId();
            providerShippingAmount = shippingQuote.shippingAmount()
                    .setScale(2, RoundingMode.HALF_UP);
            customerShippingAmount = shippingQuote.customerShippingAmount()
                    .setScale(2, RoundingMode.HALF_UP);
            shippingPaymentBy = shippingQuote.paymentBy();
            shippingCurrency = shippingQuote.currency();
            shippingQuotedAt = shippingQuote.quotedAt();
        }

        List<ProductEntity> products = productRepository.findAllByMerchantIdAndIdInForUpdate(merchant.getId(), productIds);

        validateAllProductsExist(productIds, products);

        Map<Long, ProductEntity> productsById = products.stream().collect(Collectors.toMap(ProductEntity::getId, Function.identity()));

        CustomerEntity customer = customerService.findOrCreateForOrder(
                merchant.getId(),
                request.customerName(),
                request.customerEmail(),
                request.customerPhone());

        OrderEntity order = OrderEntity.builder()
                .merchantId(merchant.getId())
                .customerId(customer.getId())
                .customerName(customer.getName())
                .customerEmail(customer.getEmail())
                .customerPhone(customer.getPhone())
                .shippingProvider(destination == null ? null : destination.provider())
                .shippingServiceId(shippingServiceId)
                .shippingPaymentBy(shippingPaymentBy)
                .shippingCurrency(shippingCurrency)
                .shippingQuotedAt(shippingQuotedAt)
                .destinationBranchId(destination == null ? null : destination.branchId())
                .destinationCountryCode(destination == null ? null : destination.countryCode())
                .destinationCity(destination == null ? null : destination.city())
                .destinationArea(destination == null ? null : destination.area())
                .destinationAddress(destination == null ? null : destination.address())
                .destinationLatitude(destination == null ? null : destination.latitude())
                .destinationLongitude(destination == null ? null : destination.longitude())
                .notes(normalizeNotes(request.notes()))
                .orderStatus(OrderStatus.Pending)
                .paymentStatus(PaymentStatus.Pending)
                .subtotal(ZERO_MONEY)
                .providerShippingAmount(providerShippingAmount)
                .shippingAmount(customerShippingAmount)
                .totalAmount(ZERO_MONEY)
                .build();

        BigDecimal subtotal = ZERO_MONEY;

        for (Map.Entry<Long, Integer> entry : requestedQuantities.entrySet()) {
            ProductEntity product = productsById.get(entry.getKey());

            int quantity = entry.getValue();

            validateProductForOrder(product, quantity);

            product.setStockQuantity(product.getStockQuantity() - quantity);

            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);

            OrderItemEntity orderItem = OrderItemEntity.builder()
                    .productId(product.getId())
                    .productName(product.getName())
                    .quantity(quantity)
                    .unitPrice(product.getPrice())
                    .unitCost(product.getUnitCost())
                    .lineTotal(lineTotal)
                    .widthCM(product.getWidthCM())
                    .heightCM(product.getHeightCM())
                    .lengthCM(product.getLengthCM())
                    .fragile(product.isFragile())
                    .allowInspection(product.isAllowInspection())
                    .allowTesting(product.isAllowTesting())
                    .build();

            order.addItem(orderItem);
            subtotal = subtotal.add(lineTotal);
        }

        subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);

        order.setSubtotal(subtotal);
        order.setProviderShippingAmount(providerShippingAmount);
        order.setShippingAmount(customerShippingAmount);
        order.setTotalAmount(
                subtotal.add(customerShippingAmount).setScale(2, RoundingMode.HALF_UP)
        );

        OrderEntity savedOrder = orderRepository.save(order);

        notificationService.orderReceived(savedOrder);
        erpNextOrderSyncQueue.enqueueCreate(savedOrder);

        PublicOrderResponse response = toPublicResponse(savedOrder, merchantCurrency(merchant));

        customerService.recordOrder(merchant.getId(), customer.getId());

        return response;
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

        OrderEntity orderEntity =
                orderRepository
                        .findDetailsByIdAndMerchantId(
                                orderId,
                                merchantId
                        )
                        .orElseThrow(() ->
                                new OrderNotFoundException(
                                        "Order not found"
                                )
                        );

        attachDarbShipment(orderEntity);

        return OrderConverter.converToOrder(orderEntity);
    }

    @Transactional
    public Order cancelOrder(Long merchantId, Long orderId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        OrderEntity order = getOrderForUpdate(merchantId, orderId);
        ensureDarbShipmentCanBeCancelledLocally(order);

        if (order.getOrderStatus() == OrderStatus.Cancelled) {
            if (order.getPaymentStatus() != PaymentStatus.Refunded && order.getPaymentStatus() != PaymentStatus.Cancelled) {
                if (order.getPaymentStatus() == PaymentStatus.Paid) {
                    throw new IllegalStateException("A paid order must be refunded instead of cancelled");
                }

                order.setPaymentStatus(PaymentStatus.Cancelled);
            }

            erpNextOrderSyncQueue.enqueueCancel(order);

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
        notificationService.orderStatusChanged(order, newStatus);

        if (newStatus == OrderStatus.Completed) {
            erpNextOrderSyncQueue.enqueueFulfill(order);
        }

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
            ensureDarbShipmentCanBeCancelledLocally(order);
            cancelOrderAndRestoreStock(order, merchantId);

            order.setPaymentStatus(PaymentStatus.Refunded);
            notificationService.paymentStatusChanged(
                    order,
                    PaymentStatus.Refunded
            );

            return OrderConverter.converToOrder(order);
        }

        order.setPaymentStatus(newStatus);
        notificationService.paymentStatusChanged(order, newStatus);

        if (newStatus == PaymentStatus.Paid) {
            erpNextOrderSyncQueue.enqueueInvoice(order);
        }

        return OrderConverter.converToOrder(
                order
        );
    }

    private OrderEntity getOrderForUpdate(
            Long merchantId,
            Long orderId
    ) {
        OrderEntity order =
                orderRepository
                        .findDetailsByIdAndMerchantIdForUpdate(
                                orderId,
                                merchantId
                        )
                        .orElseThrow(() ->
                                new OrderNotFoundException(
                                        "Order not found"
                                )
                        );

        order.getItems().size();
        attachDarbShipment(order);

        return order;
    }

    private void attachDarbShipment(
            OrderEntity order
    ) {
        order.setDarbAssabilShipment(
                darbAssabilShipmentRepository
                        .findByOrder_Id(order.getId())
                        .orElse(null)
        );
    }

    private void ensureDarbShipmentCanBeCancelledLocally(
            OrderEntity order
    ) {
        if (
                order.getDarbAssabilShipment() == null ||
                order.getDarbAssabilShipment().getStatus() !=
                        DarbAssabilShipmentCreationStatus.Created
        ) {
            return;
        }

        String remoteStatus =
                order.getDarbAssabilShipment()
                        .getRemoteStatus();

        boolean remotelyCancelled =
                remoteStatus != null &&
                (
                        remoteStatus.equalsIgnoreCase("cancelled") ||
                        remoteStatus.equalsIgnoreCase("cancel-confirmed") ||
                        remoteStatus.equalsIgnoreCase("deleted")
                );

        if (!remotelyCancelled) {
            throw new IllegalStateException(
                    "The Darb Assabil shipment must be cancelled remotely before the local order can be cancelled"
            );
        }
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
        notificationService.orderStatusChanged(
                order,
                OrderStatus.Cancelled
        );
        erpNextOrderSyncQueue.enqueueCancel(order);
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

    private MerchantEntity resolvePublishedMerchant(String merchantSlug) {
        String normalizedSlug = merchantSlug == null ? "" : merchantSlug.trim().toLowerCase(Locale.ROOT);

        if (normalizedSlug.isEmpty() || normalizedSlug.length() > 180 || !normalizedSlug.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) {
            throw storeUnavailable();
        }

        MerchantEntity merchant = merchantRepository.findBySlugIgnoreCase(normalizedSlug).orElseThrow(this::storeUnavailable);

        boolean published = storefrontRepository.findByMerchantId(merchant.getId())
                .filter(storefront -> storefront.getStatus() == StorefrontStatus.Published).isPresent();

        if (!published) {
            throw storeUnavailable();
        }

        return merchant;
    }

    private PublicOrderResponse toPublicResponse(OrderEntity order, String currency) {
        List<PublicOrderResponse.Item> items = order.getItems().stream()
                .map(item ->
                        new PublicOrderResponse.Item(
                                item.getProductId(),
                                item.getProductName(),
                                item.getQuantity(),
                                item.getUnitPrice(),
                                item.getLineTotal()
                        )
                )
                .toList();

        return new PublicOrderResponse(
                order.getId(),
                order.getCustomerId(),
                order.getCustomerName(),
                order.getCustomerEmail(),
                order.getCustomerPhone(),
                order.getShippingProvider(),
                order.getDestinationBranchId(),
                order.getDestinationCountryCode(),
                order.getDestinationCity(),
                order.getDestinationArea(),
                order.getDestinationAddress(),
                order.getDestinationLatitude(),
                order.getDestinationLongitude(),
                order.getNotes(),
                order.getOrderStatus(),
                order.getPaymentStatus(),
                order.getSubtotal(),
                order.getShippingAmount(),
                order.getTotalAmount(),
                currency,
                items,
                order.getCreatedAt()
        );
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException storeUnavailable() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "This store does not exist or is not published");
    }

    private String normalizeNotes(String value) {
        if (value == null) {
            return null;
        }

        String normalized = value.trim();

        if (normalized.isEmpty()) {
            return null;
        }

        if (normalized.length() > 2000) {
            throw badRequest("Order notes cannot exceed 2000 characters");
        }

        return normalized;
    }

    private String merchantCurrency(MerchantEntity merchant) {
        BeanWrapper values = PropertyAccessorFactory.forBeanPropertyAccess(merchant);

        if (!values.isReadableProperty("currencyCode")) {
            return "LYD";
        }

        Object raw = values.getPropertyValue("currencyCode");

        if (raw == null) {
            return "LYD";
        }

        String currency = raw.toString().trim().toUpperCase(Locale.ROOT);

        return currency.matches("[A-Z]{3}") ? currency : "LYD";
    }

    private Map<Long, Integer> combineDuplicateProducts(List<PublicCreateOrderRequest.Item> items) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();

        for (PublicCreateOrderRequest.Item item : items) {
            if (item == null || item.productId() == null) {
                throw badRequest("Product ID is required");
            }

            if (item.quantity() == null || item.quantity() <= 0
            ) {
                throw badRequest("Product quantity must be greater than zero");
            }

            try {
                quantities.merge(item.productId(), item.quantity(), Math::addExact);
            } catch (ArithmeticException exception) {
                throw badRequest("Product quantity is too large");
            }
        }

        return quantities;
    }

    private void validateRequest(PublicCreateOrderRequest request) {
        if (request == null) {
            throw badRequest("Order request is required");
        }

        if (request.customerName() == null || request.customerName().trim().isEmpty()) {
            throw badRequest("Customer name is required");
        }

        if (request.customerEmail() == null || request.customerEmail().trim().isEmpty()) {
            throw badRequest("Customer email is required");
        }

        if (request.items() == null || request.items().isEmpty()) {
            throw badRequest("The order must contain at least one product");
        }
    }
}