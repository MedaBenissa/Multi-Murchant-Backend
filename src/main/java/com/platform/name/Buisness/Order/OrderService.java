package com.platform.name.Buisness.Order;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Order.OrderNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Buisness.Notification.MerchantNotificationService;
import com.platform.name.Buisness.Payment.MerchantPaymentSettingsService;
import com.platform.name.Buisness.Payment.PaymentProofService;
import com.platform.name.Buisness.Subscription.MerchantSubscriptionService;
import com.platform.name.Buisness.ProductService.Digital.DigitalProductCodeCipher;
import com.platform.name.Buisness.ProductService.Digital.DigitalProductInventoryService;
import com.platform.name.Buisness.ProductService.Digital.DigitalOrderFulfillmentService;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentCreationStatus;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilShippingQuoteResponse;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderPublicRR.PublicCreateOrderRequest;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderAccessResponse;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductStatus;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Persistence.Entity.Product.ProductColorEmbeddable;
import com.platform.name.Domain.Store.StorefrontStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantEntity;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.Payment.OrderPaymentProofEntity;
import com.platform.name.Persistence.Entity.Payment.OrderPaymentProofMetadataProjection;
import com.platform.name.Persistence.Entity.Payment.OrderPaymentProofRepository;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");
    private static final int MAX_PUBLIC_ORDER_ITEMS = 50;
    private static final int MAX_PUBLIC_ITEM_QUANTITY = 100;
    private static final int MAX_PUBLIC_FIELD_LENGTH = 500;

    private record RequestedOrderLine(Long productId, int quantity, String colorHex) {
    }

    private record RequestedOrderLineKey(Long productId, String colorHex) {
    }

    private final PaymentBridge payments;
    private final jakarta.persistence.EntityManager entityManager;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final CustomerService customerService;
    private final MerchantRepository merchantRepository;
    private final StorefrontRepository storefrontRepository;
    private final MerchantSubscriptionService merchantSubscriptionService;
    private final ErpNextOrderSyncQueue erpNextOrderSyncQueue;
    private final DarbAssabilCheckoutService darbAssabilCheckoutService;
    private final DarbAssabilShipmentRepository darbAssabilShipmentRepository;
    private final OrderPaymentProofRepository paymentProofRepository;
    private final MerchantPaymentSettingsService paymentSettingsService;
    private final PaymentProofService paymentProofService;
    private final MerchantNotificationService notificationService;
    private final DigitalProductInventoryService digitalInventoryService;
    private final DigitalOrderFulfillmentService digitalOrderFulfillmentService;
    private final DigitalProductCodeCipher digitalCodeCipher;
    private final DigitalDeliveryOtpService digitalDeliveryOtpService;
    private final CustomerDeliveryEmailService customerDeliveryEmailService;
    private final OrderAccessLinkService orderAccessLinkService;

    @Transactional
    public PublicOrderResponse createOrder(
            String merchantSlug,
            PublicCreateOrderRequest request,
            String idempotencyKey
    ) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        validateRequest(request);

        List<RequestedOrderLine> requestedLines = combineDuplicateOrderLines(request.items());
        String normalizedIdempotencyKey = requireCheckoutIdempotencyKey(idempotencyKey);
        if (payments.enabled()) PaymentBridge.uuid(normalizedIdempotencyKey);
        String requestFingerprint = checkoutRequestFingerprint(request, requestedLines);

        // Serialise only requests sharing this merchant/key pair. This prevents
        // simultaneous browser retries from both passing the initial lookup.
        orderRepository.acquirePublicCheckoutIdempotencyLock(
                merchant.getId() + ":" + normalizedIdempotencyKey
        );
        OrderEntity existingOrder = orderRepository
                .findByMerchantIdAndCheckoutIdempotencyKey(merchant.getId(), normalizedIdempotencyKey)
                .orElse(null);
        if (existingOrder != null) {
            if (!constantTimeEquals(existingOrder.getCheckoutRequestFingerprint(), requestFingerprint)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This checkout key was already used for different order details");
            }
            if (payments.enabled()) return payments.replay(merchant.getId(), normalizedIdempotencyKey);
            // The original response may have been lost after the order was
            // committed. Issue a replacement access capability, rather than
            // creating another customer, order, stock reservation, or payment.
            String replacementAccessToken = digitalCodeCipher.newPublicToken();
            existingOrder.setPublicAccessTokenHash(digitalCodeCipher.sha256(replacementAccessToken));
            existingOrder.setPublicAccessTokenExpiresAt(Instant.now().plus(30, ChronoUnit.DAYS));
            return toPublicResponse(existingOrder, merchantCurrency(merchant), replacementAccessToken);
        }

        Map<Long, Integer> requestedQuantities = aggregateProductQuantities(requestedLines);
        Collection<Long> productIds = requestedQuantities.keySet();

        // Read the catalog before validating shipping/payment choices so checkout behavior can
        // depend on whether the cart contains physical or digital goods. The rows are locked
        // again before stock is changed.
        List<ProductEntity> catalogProducts = productRepository.findAllByMerchantIdAndIdIn(
                merchant.getId(), productIds
        );
        validateAllProductsExist(productIds, catalogProducts);
        Map<Long, ProductEntity> catalogById = catalogProducts.stream()
                .collect(Collectors.toMap(ProductEntity::getId, Function.identity()));
        for (Map.Entry<Long, Integer> entry : requestedQuantities.entrySet()) {
            validateProductForOrder(catalogById.get(entry.getKey()), entry.getValue());
        }
        for (RequestedOrderLine line : requestedLines) {
            validateColorSelection(catalogById.get(line.productId()), line.colorHex(), line.quantity());
        }

        boolean containsDigital = catalogProducts.stream()
                .anyMatch(product -> product.getProductType() == ProductType.Digital);
        Map<Long, Integer> physicalQuantities = requestedQuantities.entrySet().stream()
                .filter(entry -> catalogById.get(entry.getKey()).getProductType() != ProductType.Digital)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
        List<ProductEntity> physicalProducts = catalogProducts.stream()
                .filter(product -> product.getProductType() != ProductType.Digital)
                .toList();

        MerchantPaymentSettingsService.CheckoutPayment checkoutPayment =
                paymentSettingsService.validateCheckout(
                        merchant.getId(),
                        request.paymentMethod(),
                        false
                );
        if (containsDigital && checkoutPayment.method() == PaymentMethod.Cash) {
            throw new IllegalArgumentException(
                    "Cash on delivery is not available for carts containing digital products"
            );
        }
        ValidatedDestination destination = physicalQuantities.isEmpty()
                ? null
                : darbAssabilCheckoutService.validateDestination(merchant.getId(), request);

        BigDecimal providerShippingAmount = ZERO_MONEY;
        BigDecimal customerShippingAmount = ZERO_MONEY;
        String shippingServiceId = null;
        String shippingPaymentBy = null;
        String shippingCurrency = null;
        Instant shippingQuotedAt = null;
        if (!physicalQuantities.isEmpty()) {
            DarbAssabilShippingQuoteResponse shippingQuote = darbAssabilCheckoutService.quoteForOrder(
                    merchant,
                    destination,
                    physicalQuantities,
                    physicalProducts
            );
            shippingServiceId = shippingQuote.serviceId();
            providerShippingAmount = shippingQuote.shippingAmount().setScale(2, RoundingMode.HALF_UP);
            customerShippingAmount = shippingQuote.customerShippingAmount().setScale(2, RoundingMode.HALF_UP);
            shippingPaymentBy = shippingQuote.paymentBy();
            shippingCurrency = shippingQuote.currency();
            shippingQuotedAt = shippingQuote.quotedAt();
        }

        // Evict the preflight copies so product and color balances are read under lock.
        catalogProducts.forEach(entityManager::detach);
        List<ProductEntity> products = productRepository.findAllByMerchantIdAndIdInForUpdate(
                merchant.getId(), productIds
        );
        validateAllProductsExist(productIds, products);
        Map<Long, ProductEntity> productsById = products.stream()
                .collect(Collectors.toMap(ProductEntity::getId, Function.identity()));
        for (Map.Entry<Long, Integer> entry : requestedQuantities.entrySet()) {
            validateProductForOrder(productsById.get(entry.getKey()), entry.getValue());
        }
        for (RequestedOrderLine line : requestedLines) {
            validateColorSelection(productsById.get(line.productId()), line.colorHex(), line.quantity());
        }

        CustomerEntity customer = customerService.findOrCreateForOrder(
                merchant.getId(),
                request.customerName(),
                request.customerEmail(),
                request.customerPhone()
        );

        String orderAccessToken = digitalCodeCipher.newPublicToken();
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
                .destinationGoogleMapsUrl(destination == null ? null : destination.googleMapsUrl())
                .destinationLatitude(destination == null ? null : destination.latitude())
                .destinationLongitude(destination == null ? null : destination.longitude())
                .notes(normalizeNotes(request.notes()))
                .orderStatus(OrderStatus.Pending)
                .paymentMethod(checkoutPayment.method())
                .paymentStatus(checkoutPayment.initialStatus())
                .subtotal(ZERO_MONEY)
                .providerShippingAmount(providerShippingAmount)
                .shippingAmount(customerShippingAmount)
                .totalAmount(ZERO_MONEY)
                .amountDueNow(ZERO_MONEY)
                .cashDueOnDelivery(ZERO_MONEY)
                .publicAccessTokenHash(digitalCodeCipher.sha256(orderAccessToken))
                .publicAccessTokenExpiresAt(Instant.now().plus(30, ChronoUnit.DAYS))
                .checkoutIdempotencyKey(normalizedIdempotencyKey)
                .checkoutRequestFingerprint(requestFingerprint)
                .build();

        BigDecimal subtotal = ZERO_MONEY;
        for (RequestedOrderLine line : requestedLines) {
            ProductEntity product = productsById.get(line.productId());
            int quantity = line.quantity();
            ProductColorEmbeddable selectedColor = validateColorSelection(product, line.colorHex(), quantity);

            // Physical inventory is adjusted directly. Digital inventory is decremented when
            // concrete codes are reserved after the order has an ID.
            if (product.getProductType() != ProductType.Digital) {
                product.setStockQuantity(product.getStockQuantity() - quantity);
                if (selectedColor != null) {
                    selectedColor.setStockQuantity(selectedColor.getStockQuantity() - quantity);
                }
            }

            BigDecimal unitPrice = selectedColor == null ? product.getPrice() : selectedColor.getPrice();
            BigDecimal unitCost = selectedColor == null ? product.getUnitCost() : selectedColor.getUnitCost();
            String colorImageUrl = selectedColor == null || selectedColor.getImageUrls() == null
                    || selectedColor.getImageUrls().isEmpty()
                    ? null
                    : selectedColor.getImageUrls().getFirst();
            BigDecimal lineTotal = unitPrice
                    .multiply(BigDecimal.valueOf(quantity))
                    .setScale(2, RoundingMode.HALF_UP);
            OrderItemEntity orderItem = OrderItemEntity.builder()
                    .productId(product.getId())
                    .productName(product.getName())
                    .colorName(selectedColor == null ? null : selectedColor.getName())
                    .colorHex(selectedColor == null ? null : selectedColor.getHex())
                    .colorSku(selectedColor == null ? null : selectedColor.getSku())
                    .colorImageUrl(colorImageUrl)
                    .quantity(quantity)
                    .unitPrice(unitPrice)
                    .unitCost(unitCost)
                    .lineTotal(lineTotal)
                    .productType(product.getProductType())
                    .digitalInstructions(product.getDigitalInstructions())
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
        BigDecimal totalAmount = subtotal.add(customerShippingAmount).setScale(2, RoundingMode.HALF_UP);
        order.setTotalAmount(totalAmount);

        if (checkoutPayment.method() == PaymentMethod.Cash) {
            order.setAmountDueNow(ZERO_MONEY);
            order.setCashDueOnDelivery(totalAmount);
        } else {
            order.setAmountDueNow(subtotal);
            order.setCashDueOnDelivery(customerShippingAmount);
        }

        OrderEntity savedOrder = orderRepository.save(order);
        // Reserving codes is part of the same database transaction as order creation. If there
        // are not enough codes, the order and all physical stock changes roll back together.
        digitalInventoryService.reserveForOrder(savedOrder, productsById);

        notificationService.orderReceived(savedOrder);
        erpNextOrderSyncQueue.enqueueCreate(savedOrder);
        PublicOrderResponse response = toPublicResponse(
                savedOrder, merchantCurrency(merchant), orderAccessToken
        );
        if (payments.enabled()) payments.record(merchant.getId(), normalizedIdempotencyKey, response);
        sendOrderAccessLinkSafely(savedOrder, merchant.getName(), merchant.getSlug(), orderAccessToken);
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
        attachPaymentProof(orderEntity);

        return OrderConverter.converToOrder(orderEntity);
    }

    @Transactional(readOnly = true)
    public PublicOrderAccessResponse getPublicOrderAccess(
            String merchantSlug,
            Long orderId,
            String publicToken,
            String revealToken
    ) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        if (publicToken == null || publicToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }
        OrderEntity order = orderRepository.findDetailsByIdAndMerchantId(orderId, merchant.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!matchesPublicAccessToken(order, publicToken)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }

        boolean revealAllowed = digitalDeliveryOtpService.hasValidRevealToken(order, revealToken);
        List<PublicOrderAccessResponse.DigitalDelivery> deliveries = revealAllowed
                ? digitalInventoryService.deliveredForOrder(order)
                .stream()
                .map(delivery -> new PublicOrderAccessResponse.DigitalDelivery(
                        delivery.productId(), delivery.productName(), delivery.instructions(), delivery.codes()
                )).toList()
                : List.of();

        return new PublicOrderAccessResponse(
                order.getId(),
                order.getOrderStatus(),
                order.getPaymentStatus(),
                revealAllowed && !deliveries.isEmpty(),
                deliveries,
                toPublicResponse(order, merchantCurrency(merchant), null)
        );
    }

    @Transactional
    public PublicOrderAccessResponse submitPublicBankTransferProof(
            String merchantSlug,
            Long orderId,
            String publicToken,
            PaymentProofService.ValidatedPaymentProof paymentProof
    ) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        if (publicToken == null || publicToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }

        OrderEntity order = orderRepository
                .findDetailsByIdAndMerchantIdForUpdate(orderId, merchant.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!matchesPublicAccessToken(order, publicToken)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }
        if (order.getPaymentMethod() != PaymentMethod.BankTransfer) {
            throw badRequest("Payment proof can only be uploaded for bank transfer orders");
        }
        if (order.getPaymentStatus() == PaymentStatus.Paid
                || order.getPaymentStatus() == PaymentStatus.Refunded
                || order.getPaymentStatus() == PaymentStatus.Cancelled
                || order.getOrderStatus() == OrderStatus.Cancelled) {
            throw badRequest("Payment proof can no longer be changed for this order");
        }

        OrderPaymentProofEntity existingProof = paymentProofRepository
                .findByOrderIdAndMerchantId(order.getId(), merchant.getId())
                .orElse(null);
        if (existingProof == null) {
            OrderPaymentProofEntity savedProof = paymentProofService.saveProof(order, paymentProof);
            attachPaymentProof(order, savedProof);
            notificationService.paymentProofSubmitted(order);
        } else {
            attachPaymentProof(order, existingProof);
        }

        return getPublicOrderAccess(merchantSlug, orderId, publicToken, null);
    }

    @Transactional
    public com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpResponse requestDigitalDeliveryOtp(
            String merchantSlug, Long orderId, String publicToken
    ) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        OrderEntity order = orderRepository.findDetailsByIdAndMerchantId(orderId, merchant.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!matchesPublicAccessToken(order, publicToken)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }
        return digitalDeliveryOtpService.sendCode(order, merchant.getName(), merchant.getSlug(), publicToken.trim());
    }

    @Transactional
    public com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpVerificationResponse verifyDigitalDeliveryOtp(
            String merchantSlug, Long orderId, String publicToken, String code
    ) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        OrderEntity order = orderRepository.findDetailsByIdAndMerchantId(orderId, merchant.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!matchesPublicAccessToken(order, publicToken)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }
        return digitalDeliveryOtpService.verifyCode(order, code);
    }

    @Transactional(readOnly = true)
    public void authorizeCancellation(Long merchantId, Long orderId, String subject) {
        requirePaymentAdmin(merchantId,subject);
        OrderEntity order = orderRepository.findDetailsByIdAndMerchantId(orderId, merchantId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));
        ensureNoPendingCapture(order);
        if (order.getPaymentStatus() == PaymentStatus.Paid || order.getOrderStatus() == OrderStatus.Completed)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Review the payment before cancelling");
    }

    private void ensureNoPendingCapture(OrderEntity order) {
        if (order.getPaymentMethod() == PaymentMethod.EzonePay && payments.enabled()
                && order.getOrderStatus() != OrderStatus.Cancelled)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Wait for settlement or request a refund");
    }

    @Transactional
    public void requestRefund(Long merchant, Long orderId, String subject, String key, BigDecimal amount) {
        requirePaymentAdmin(merchant,subject);
        payments.requestRefund(getOrderForUpdate(merchant,orderId),key,amount);
    }

    private void requirePaymentAdmin(Long merchant, String subject) {
        var user = userRepository.findByAuthProviderId(subject).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN));
        var member = membershipRepository.findByUserIdAndMerchantIdAndStatus(user.getId(),merchant,MembershipStatus.Active)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        if (!Set.of("Admin","Owner").contains(member.getRole().name()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @Transactional
    public void recordPaymentOutcome(PaymentBridge.Outcome event) {
        var op = event.operation();
        OrderEntity order = getOrderForUpdate(op.merchantId(),op.subjectId());
        if (!payments.receive(event,order)) return;
        if ("REFUND".equals(op.kind())) {
            if ("SUCCEEDED".equals(event.state()) && event.refunded().compareTo(order.getAmountDueNow()) == 0) {
                order.setPaymentStatus(PaymentStatus.Refunded);
                notificationService.paymentStatusChanged(order,PaymentStatus.Refunded);
            }
            return;
        }
        if (order.getPaymentStatus() != PaymentStatus.Pending || order.getOrderStatus() == OrderStatus.Cancelled)
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        switch (event.state()) {
            case "SUCCEEDED" -> {
                order.setPaymentStatus(PaymentStatus.Paid);
                order.setPaidAt(Instant.now());
                digitalOrderFulfillmentService.fulfillPaidOrder(order);
                erpNextOrderSyncQueue.enqueueInvoice(order);
            }
            case "DECLINED" -> {
                order.setPaymentStatus(PaymentStatus.Failed);
                cancelOrderAndRestoreStock(order,op.merchantId());
            }
            case "REVIEW" -> order.setPaymentStatus(PaymentStatus.AwaitingReview);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        notificationService.paymentStatusChanged(order,order.getPaymentStatus());
        sendPaymentStatusEmailSafely(order,order.getPaymentStatus());
    }

    @Transactional
    public Order cancelOrder(Long merchantId, Long orderId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        OrderEntity order = getOrderForUpdate(merchantId, orderId);
        ensureNoPendingCapture(order);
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
            notificationService.paymentStatusChanged(order, PaymentStatus.Cancelled);
            sendPaymentStatusEmailSafely(order, PaymentStatus.Cancelled);
        }

        return OrderConverter.converToOrder(order);
    }

    @Transactional
    public void expireUnpaidBankTransferOrder(Long orderId, Instant cutoff) {
        if (orderId == null || cutoff == null) return;
        OrderEntity order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getPaymentMethod() != PaymentMethod.BankTransfer
                || order.getPaymentStatus() != PaymentStatus.AwaitingReview
                || order.getOrderStatus() == OrderStatus.Cancelled
                || order.getCreatedAt() == null || !order.getCreatedAt().isBefore(cutoff)) {
            return;
        }
        if (paymentProofRepository.existsByOrderIdAndMerchantId(orderId, order.getMerchantId())) return;
        cancelOrderAndRestoreStock(order, order.getMerchantId());
        order.setPaymentStatus(PaymentStatus.Cancelled);
        notificationService.paymentStatusChanged(order, PaymentStatus.Cancelled);
        sendPaymentStatusEmailSafely(order, PaymentStatus.Cancelled);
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

        if (order.getPaymentMethod() == PaymentMethod.EzonePay && payments.enabled()
                && order.getPaymentStatus() != PaymentStatus.Paid)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment is not settled");
        validateOrderStatusTransition(order.getOrderStatus(), newStatus);

        order.setOrderStatus(newStatus);
        notificationService.orderStatusChanged(order, newStatus);
        sendOrderStatusEmailSafely(order, newStatus);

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

        if (order.getPaymentMethod() == PaymentMethod.EzonePay) {
            throw new IllegalArgumentException(
                    "Ezone Pay payment status is controlled by verified provider webhooks"
            );
        }

        if (order.getPaymentMethod() == PaymentMethod.BankTransfer) {
            throw new IllegalArgumentException(
                    "Use the bank-transfer approve or reject action so a payment proof is always reviewed"
            );
        }

        if (newStatus == PaymentStatus.AwaitingReview) {
            throw new IllegalArgumentException(
                    "Awaiting review is assigned automatically when a bank transfer order is placed"
            );
        }

        if (newStatus == PaymentStatus.Paid && order.getPaymentStatus() != PaymentStatus.Paid) {
            order.setPaidAt(Instant.now());
        }

        if (order.getPaymentStatus() == newStatus) {
            if (newStatus == PaymentStatus.Paid) {
                digitalOrderFulfillmentService.fulfillPaidOrder(order);
            }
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
            sendPaymentStatusEmailSafely(order, PaymentStatus.Refunded);

            return OrderConverter.converToOrder(order);
        }

        order.setPaymentStatus(newStatus);
        notificationService.paymentStatusChanged(order, newStatus);
        sendPaymentStatusEmailSafely(order, newStatus);

        if (newStatus == PaymentStatus.Paid) {
            OrderStatus statusBeforeFulfillment = order.getOrderStatus();
            digitalOrderFulfillmentService.fulfillPaidOrder(order);
            if (statusBeforeFulfillment != OrderStatus.Completed && order.getOrderStatus() == OrderStatus.Completed) {
                sendOrderStatusEmailSafely(order, OrderStatus.Completed);
            }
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
        attachPaymentProof(order);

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

    private void attachPaymentProof(OrderEntity order) {
        paymentProofRepository
                .findMetadataByOrderIdAndMerchantId(order.getId(), order.getMerchantId())
                .ifPresentOrElse(
                        proof -> attachPaymentProof(order, proof),
                        () -> order.setPaymentProofAvailable(false)
                );
    }

    private void attachPaymentProof(
            OrderEntity order,
            OrderPaymentProofEntity proof
    ) {
        order.setPaymentProofAvailable(true);
        order.setPaymentProofFileName(proof.getOriginalFileName());
        order.setPaymentProofContentType(proof.getContentType());
        order.setPaymentProofFileSize(proof.getFileSize());
        order.setPaymentProofUploadedAt(proof.getUploadedAt());
        order.setPaymentProofReviewedAt(proof.getReviewedAt());
    }

    private void attachPaymentProof(
            OrderEntity order,
            OrderPaymentProofMetadataProjection proof
    ) {
        order.setPaymentProofAvailable(true);
        order.setPaymentProofFileName(proof.getOriginalFileName());
        order.setPaymentProofContentType(proof.getContentType());
        order.setPaymentProofFileSize(proof.getFileSize());
        order.setPaymentProofUploadedAt(proof.getUploadedAt());
        order.setPaymentProofReviewedAt(proof.getReviewedAt());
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
            ProductEntity product = productsById.get(item.getProductId());
            if (product.getProductType() == ProductType.Digital) {
                continue;
            }
            product.setStockQuantity(product.getStockQuantity() + item.getQuantity());
            restoreColorStock(product, item);
        }

        digitalInventoryService.releaseForCancelledOrder(order, productsById);

        order.setOrderStatus(
                OrderStatus.Cancelled
        );
        notificationService.orderStatusChanged(
                order,
                OrderStatus.Cancelled
        );
        erpNextOrderSyncQueue.enqueueCancel(order);
        sendOrderStatusEmailSafely(order, OrderStatus.Cancelled);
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
                            newStatus == PaymentStatus.Paid
                                    || newStatus == PaymentStatus.Failed;

                    case AwaitingReview ->
                            newStatus == PaymentStatus.Paid
                                    || newStatus == PaymentStatus.Failed;

                    case Failed ->
                            newStatus == PaymentStatus.Pending
                                    || newStatus == PaymentStatus.AwaitingReview
                                    || newStatus == PaymentStatus.Paid;

                    case Paid ->
                            newStatus == PaymentStatus.Refunded;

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

        if (!merchantSubscriptionService.isStorefrontAccessAllowed(merchant.getId())) {
            throw storeUnavailable();
        }

        boolean published = storefrontRepository.findByMerchantId(merchant.getId())
                .filter(storefront -> storefront.getStatus() == StorefrontStatus.Published).isPresent();

        if (!published) {
            throw storeUnavailable();
        }

        return merchant;
    }

    private PublicOrderResponse toPublicResponse(OrderEntity order, String currency, String orderAccessToken) {
        List<PublicOrderResponse.Item> items = order.getItems().stream()
                .map(item ->
                        new PublicOrderResponse.Item(
                                item.getProductId(),
                                item.getProductName(),
                                item.getColorName(),
                                item.getColorHex(),
                                item.getColorSku(),
                                item.getColorImageUrl(),
                                item.getQuantity(),
                                item.getUnitPrice(),
                                item.getLineTotal(),
                                item.getProductType(),
                                item.getDigitalInstructions()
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
                order.getDestinationGoogleMapsUrl(),
                order.getDestinationLatitude(),
                order.getDestinationLongitude(),
                order.getNotes(),
                order.getOrderStatus(),
                order.getPaymentMethod(),
                order.getPaymentStatus(),
                order.isPaymentProofAvailable(),
                order.getSubtotal(),
                order.getShippingAmount(),
                order.getTotalAmount(),
                order.getAmountDueNow(),
                order.getCashDueOnDelivery(),
                currency,
                items,
                order.getCreatedAt(),
                null,
                null,
                orderAccessToken,
                null
        );
    }

    private boolean constantTimeEquals(String left, String right) {
        if (left == null || right == null) return false;
        return java.security.MessageDigest.isEqual(
                left.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                right.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );
    }

    private String requireCheckoutIdempotencyKey(String value) {
        String key = value == null ? "" : value.trim();
        if (!key.matches("[A-Za-z0-9_-]{16,80}")) {
            throw badRequest("A valid Idempotency-Key header is required to create an order");
        }
        return key;
    }

    private String checkoutRequestFingerprint(
            PublicCreateOrderRequest request,
            List<RequestedOrderLine> lines
    ) {
        StringBuilder value = new StringBuilder("public-checkout-v1");
        fingerprintField(value, request.customerName());
        fingerprintField(value, request.customerEmail());
        fingerprintField(value, request.customerPhone());
        fingerprintField(value, request.destinationBranchId());
        fingerprintField(value, request.destinationCity());
        fingerprintField(value, request.destinationArea());
        fingerprintField(value, request.destinationAddress());
        fingerprintField(value, request.destinationGoogleMapsUrl());
        fingerprintField(value, request.notes());
        fingerprintField(value, request.paymentMethod() == null ? null : request.paymentMethod().name());
        lines.stream()
                .sorted(Comparator.comparing(RequestedOrderLine::productId)
                        .thenComparing(line -> line.colorHex() == null ? "" : line.colorHex()))
                .forEach(line -> {
                    fingerprintField(value, String.valueOf(line.productId()));
                    fingerprintField(value, String.valueOf(line.quantity()));
                    fingerprintField(value, line.colorHex());
                });
        return digitalCodeCipher.sha256(value.toString());
    }

    private void fingerprintField(StringBuilder target, String value) {
        String normalized = value == null ? "" : value.trim();
        target.append('|').append(normalized.length()).append(':').append(normalized);
    }

    private void sendOrderAccessLinkSafely(
            OrderEntity order,
            String merchantName,
            String merchantSlug,
            String orderAccessToken
    ) {
        try {
            customerDeliveryEmailService.sendOrderConfirmation(order, merchantName, merchantSlug, orderAccessToken);
        } catch (RuntimeException exception) {
            // Mail availability must not decide whether a completed checkout succeeds.
            log.warn("A customer order confirmation email could not be delivered");
        }
    }

    private void sendOrderStatusEmailSafely(OrderEntity order, OrderStatus status) {
        try {
            MerchantEntity merchant = merchantRepository.findById(order.getMerchantId()).orElse(null);
            if (merchant == null) return;
            customerDeliveryEmailService.sendOrderStatusUpdate(
                    order, merchant.getName(), merchant.getSlug(), orderAccessLinkService.issue(order), status
            );
        } catch (RuntimeException exception) {
            log.warn("A customer order-status email could not be delivered");
        }
    }

    private void sendPaymentStatusEmailSafely(OrderEntity order, PaymentStatus status) {
        try {
            MerchantEntity merchant = merchantRepository.findById(order.getMerchantId()).orElse(null);
            if (merchant == null) return;
            customerDeliveryEmailService.sendPaymentStatusUpdate(
                    order, merchant.getName(), merchant.getSlug(), orderAccessLinkService.issue(order), status
            );
        } catch (RuntimeException exception) {
            log.warn("A customer payment-status email could not be delivered");
        }
    }

    private boolean matchesPublicAccessToken(OrderEntity order, String publicToken) {
        if (order == null || publicToken == null || publicToken.isBlank()) return false;
        String suppliedHash = digitalCodeCipher.sha256(publicToken.trim());
        Instant now = Instant.now();
        boolean primaryMatches = order.getPublicAccessTokenExpiresAt() != null
                && order.getPublicAccessTokenExpiresAt().isAfter(now)
                && constantTimeEquals(order.getPublicAccessTokenHash(), suppliedHash);
        boolean approvedLinkMatches = order.getDigitalDeliveryAccessTokenExpiresAt() != null
                && order.getDigitalDeliveryAccessTokenExpiresAt().isAfter(now)
                && constantTimeEquals(order.getDigitalDeliveryAccessTokenHash(), suppliedHash);
        return primaryMatches || approvedLinkMatches;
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

    private List<RequestedOrderLine> combineDuplicateOrderLines(List<PublicCreateOrderRequest.Item> items) {
        Map<RequestedOrderLineKey, Integer> quantities = new LinkedHashMap<>();

        for (PublicCreateOrderRequest.Item item : items) {
            if (item == null || item.productId() == null) {
                throw badRequest("Product ID is required");
            }

            if (item.quantity() == null || item.quantity() <= 0
            ) {
                throw badRequest("Product quantity must be greater than zero");
            }
            if (item.quantity() > MAX_PUBLIC_ITEM_QUANTITY) {
                throw badRequest("Product quantity exceeds the allowed limit");
            }

            try {
                RequestedOrderLineKey key = new RequestedOrderLineKey(
                        item.productId(),
                        normalizeColorHex(item.colorHex())
                );
                quantities.merge(key, item.quantity(), Math::addExact);
            } catch (ArithmeticException exception) {
                throw badRequest("Product quantity is too large");
            }
        }

        return quantities.entrySet().stream()
                .map(entry -> new RequestedOrderLine(
                        entry.getKey().productId(),
                        entry.getValue(),
                        entry.getKey().colorHex()
                ))
                .toList();
    }

    private Map<Long, Integer> aggregateProductQuantities(List<RequestedOrderLine> requestedLines) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (RequestedOrderLine line : requestedLines) {
            try {
                int total = Math.addExact(quantities.getOrDefault(line.productId(), 0), line.quantity());
                if (total > MAX_PUBLIC_ITEM_QUANTITY) {
                    throw badRequest("Product quantity exceeds the allowed limit");
                }
                quantities.put(line.productId(), total);
            } catch (ArithmeticException exception) {
                throw badRequest("Product quantity is too large");
            }
        }
        return quantities;
    }

    private ProductColorEmbeddable validateColorSelection(
            ProductEntity product,
            String selectedHex,
            int quantity
    ) {
        List<ProductColorEmbeddable> colors = product.getColors() == null ? List.of() : product.getColors();
        String normalized = normalizeColorHex(selectedHex);
        if (colors.isEmpty()) {
            if (normalized != null) throw badRequest("This product does not have color options");
            return null;
        }
        if (product.getProductType() == ProductType.Digital || normalized == null) {
            throw badRequest("Choose a color before checkout");
        }
        ProductColorEmbeddable selected = colors.stream()
                .filter(color -> normalized.equals(color.getHex()))
                .findFirst()
                .orElseThrow(() -> badRequest("The selected color is unavailable"));
        if (selected.getStockQuantity() < quantity) {
            throw badRequest("The selected color does not have enough stock");
        }
        return selected;
    }

    private void restoreColorStock(ProductEntity product, OrderItemEntity item) {
        if (item.getColorHex() == null || product.getColors() == null) return;
        product.getColors().stream()
                .filter(color -> item.getColorHex().equals(color.getHex()))
                .findFirst()
                .ifPresent(color -> color.setStockQuantity(
                        Math.addExact(color.getStockQuantity(), item.getQuantity())
                ));
    }

    private String normalizeColorHex(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("#[0-9A-F]{6}")) throw badRequest("The selected color is invalid");
        return normalized;
    }

    private void validateRequest(PublicCreateOrderRequest request) {
        if (request == null) {
            throw badRequest("Order request is required");
        }

        if (request.customerName() == null || request.customerName().trim().isEmpty()) {
            throw badRequest("Customer name is required");
        }
        if (request.customerName().trim().length() > 160) {
            throw badRequest("Customer name is too long");
        }

        if (request.customerEmail() == null || request.customerEmail().trim().isEmpty()) {
            throw badRequest("Customer email is required");
        }
        String email = request.customerEmail().trim();
        if (email.length() > 254 || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw badRequest("Customer email is invalid");
        }

        if (request.customerPhone() == null || request.customerPhone().trim().isEmpty()) {
            throw badRequest("Customer phone is required");
        }

        if (request.items() == null || request.items().isEmpty()) {
            throw badRequest("The order must contain at least one product");
        }
        if (request.items().size() > MAX_PUBLIC_ORDER_ITEMS) {
            throw badRequest("The order contains too many items");
        }
        validatePublicText(request.customerPhone(), "Customer phone");
        validatePublicText(request.destinationBranchId(), "Destination branch");
        validatePublicText(request.destinationCity(), "Destination city");
        validatePublicText(request.destinationArea(), "Destination area");
        validatePublicText(request.destinationAddress(), "Destination address");
        if (request.destinationGoogleMapsUrl() != null && request.destinationGoogleMapsUrl().trim().length() > 2048) {
            throw badRequest("Google Maps location link is too long");
        }
        if (request.notes() != null && request.notes().trim().length() > 2000) {
            throw badRequest("Order notes are too long");
        }
    }

    private void validatePublicText(String value, String field) {
        if (value != null && value.trim().length() > MAX_PUBLIC_FIELD_LENGTH) {
            throw badRequest(field + " is too long");
        }
    }
}
