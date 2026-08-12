package com.platform.name.Integration.ErpNext.EzonePay;

import com.platform.name.Buisness.Exceptions.Integration.EzonePayIntegrationException;
import com.platform.name.Buisness.Exceptions.Order.OrderNotFoundException;
import com.platform.name.Buisness.Notification.MerchantNotificationService;
import com.platform.name.Buisness.Order.CustomerDeliveryEmailService;
import com.platform.name.Buisness.Order.OrderAccessLinkService;
import com.platform.name.Buisness.ProductService.Digital.DigitalOrderFulfillmentService;
import com.platform.name.Buisness.ProductService.Digital.DigitalProductInventoryService;
import com.platform.name.Buisness.Subscription.MerchantSubscriptionService;
import com.platform.name.Config.EzonePay.EzonePayIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayPaymentStatus;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayPublicPaymentStatusResponse;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayReconciliationResponse;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Domain.Store.StorefrontStatus;
import com.platform.name.Integration.ErpNext.ErpNextOrderSyncQueue;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentService;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayConnectionRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayPaymentEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayPaymentRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantEntity;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class EzonePayPaymentService {
    private static final Logger log = LoggerFactory.getLogger(EzonePayPaymentService.class);
    private static final Set<EzonePayPaymentStatus> PENDING_STATUSES = Set.of(
            EzonePayPaymentStatus.Creating,
            EzonePayPaymentStatus.AwaitingPayment
    );

    private final EzonePayConnectionService connectionService;
    private final EzonePayConnectionRepository connectionRepository;
    private final EzonePayPaymentRepository paymentRepository;
    private final EzonePayClient client;
    private final EzonePaySecretCipher cipher;
    private final EzonePayIntegrationProperties properties;
    private final MerchantRepository merchantRepository;
    private final StorefrontRepository storefrontRepository;
    private final MerchantSubscriptionService merchantSubscriptionService;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final MerchantNotificationService notificationService;
    private final ErpNextOrderSyncQueue erpNextOrderSyncQueue;
    private final DigitalOrderFulfillmentService digitalOrderFulfillmentService;
    private final DigitalProductInventoryService digitalInventoryService;
    private final CustomerDeliveryEmailService customerDeliveryEmailService;
    private final OrderAccessLinkService orderAccessLinkService;
    private final TransactionTemplate transactionTemplate;

    public EzonePayPaymentService(
            EzonePayConnectionService connectionService,
            EzonePayConnectionRepository connectionRepository,
            EzonePayPaymentRepository paymentRepository,
            EzonePayClient client,
            EzonePaySecretCipher cipher,
            EzonePayIntegrationProperties properties,
            MerchantRepository merchantRepository,
            StorefrontRepository storefrontRepository,
            MerchantSubscriptionService merchantSubscriptionService,
            OrderRepository orderRepository,
            ProductRepository productRepository,
            MerchantNotificationService notificationService,
            ErpNextOrderSyncQueue erpNextOrderSyncQueue,
            DigitalOrderFulfillmentService digitalOrderFulfillmentService,
            DigitalProductInventoryService digitalInventoryService,
            CustomerDeliveryEmailService customerDeliveryEmailService,
            OrderAccessLinkService orderAccessLinkService,
            PlatformTransactionManager transactionManager
    ) {
        this.connectionService = connectionService;
        this.connectionRepository = connectionRepository;
        this.paymentRepository = paymentRepository;
        this.client = client;
        this.cipher = cipher;
        this.properties = properties;
        this.merchantRepository = merchantRepository;
        this.storefrontRepository = storefrontRepository;
        this.merchantSubscriptionService = merchantSubscriptionService;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.notificationService = notificationService;
        this.erpNextOrderSyncQueue = erpNextOrderSyncQueue;
        this.digitalOrderFulfillmentService = digitalOrderFulfillmentService;
        this.digitalInventoryService = digitalInventoryService;
        this.customerDeliveryEmailService = customerDeliveryEmailService;
        this.orderAccessLinkService = orderAccessLinkService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public CreatedPayment createPaymentLink(String merchantSlug, Long orderId, String orderAccessToken) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        EzonePayConnectionEntity connection = connectionService.requireCheckoutReadyConnection(merchant.getId());

        PaymentPreparation preparation = transactionTemplate.execute(status -> preparePayment(merchant, connection, orderId));
        if (preparation == null) throw internalFailure("EZONE_PAY_PAYMENT_PREPARATION_FAILED", "The payment could not be prepared");

        // A client may retry after the backend committed the order but before
        // its response reached the browser. Reuse the already-created provider
        // link instead of asking Ezone Pay to create a duplicate link.
        if (preparation.existingRedirectUrl() != null) {
            return new CreatedPayment(preparation.existingRedirectUrl(), preparation.publicToken());
        }

        try {
            JsonNode response = client.createPaymentLink(
                    connectionService.apiKey(connection),
                    paymentLinkPayload(merchantSlug, preparation, connection, orderAccessToken)
            );
            CreatedRemoteLink remote = parseCreatedLink(response);
            transactionTemplate.executeWithoutResult(status -> storeCreatedLink(preparation.paymentId(), remote));
            return new CreatedPayment(remote.url(), preparation.publicToken());
        } catch (EzonePayIntegrationException exception) {
            transactionTemplate.executeWithoutResult(status -> failInitialization(
                    preparation.paymentId(),
                    exception.getErrorCode(),
                    exception.getReason()
            ));
            throw exception;
        } catch (RuntimeException exception) {
            transactionTemplate.executeWithoutResult(status -> failInitialization(
                    preparation.paymentId(),
                    "EZONE_PAY_PAYMENT_LINK_FAILED",
                    "The Ezone Pay payment link could not be created"
            ));
            throw exception;
        }
    }

    public EzonePayPublicPaymentStatusResponse publicStatus(
            String merchantSlug,
            Long orderId,
            String publicToken
    ) {
        MerchantEntity merchant = resolvePublishedMerchant(merchantSlug);
        if (publicToken == null || publicToken.isBlank()) throw notFound();
        EzonePayPaymentEntity payment = paymentRepository.findByOrderIdAndMerchantId(orderId, merchant.getId())
                .orElseThrow(this::notFound);
        if (!constantTimeEquals(payment.getPublicStatusTokenHash(), cipher.sha256(publicToken.trim()))) throw notFound();

        if (PENDING_STATUSES.contains(payment.getStatus())) {
            reconcilePublicReturn(payment.getId(), merchant.getId());
            payment = paymentRepository.findByOrderIdAndMerchantId(orderId, merchant.getId())
                    .orElseThrow(this::notFound);
        }

        OrderEntity order = orderRepository.findById(orderId).filter(value -> value.getMerchantId().equals(merchant.getId()))
                .orElseThrow(this::notFound);

        if (order.getPaymentStatus() == PaymentStatus.Paid
                && order.getOrderStatus() != OrderStatus.Cancelled) {
            transactionTemplate.executeWithoutResult(status -> {
                OrderEntity locked = orderRepository
                        .findDetailsByIdAndMerchantIdForUpdate(orderId, merchant.getId())
                        .orElseThrow(this::notFound);
                digitalOrderFulfillmentService.fulfillPaidOrder(locked);
            });
            order = orderRepository.findById(orderId)
                    .filter(value -> value.getMerchantId().equals(merchant.getId()))
                    .orElseThrow(this::notFound);
        }

        return new EzonePayPublicPaymentStatusResponse(
                order.getId(),
                payment.getStatus(),
                order.getPaymentStatus(),
                order.getOrderStatus(),
                order.getAmountDueNow(),
                order.getCashDueOnDelivery(),
                payment.getCurrency(),
                payment.getPaidAt(),
                publicMessage(payment.getStatus())
        );
    }

    private void reconcilePublicReturn(Long paymentId, Long merchantId) {
        PublicReconciliationClaim claim = transactionTemplate.execute(status -> {
            EzonePayPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId).orElse(null);
            if (payment == null || !payment.getMerchantId().equals(merchantId)
                    || !PENDING_STATUSES.contains(payment.getStatus())
                    || payment.getPaymentLinkId() == null) {
                return null;
            }

            Instant now = Instant.now();
            Instant earliestNextCheck = payment.getLastCheckedAt() == null
                    ? Instant.EPOCH
                    : payment.getLastCheckedAt().plus(properties.getPublicStatusReconciliationInterval());
            if (earliestNextCheck.isAfter(now)) {
                return null;
            }

            // Claim this check before making the remote call so duplicate browser polls
            // and React StrictMode cannot hammer the provider concurrently.
            payment.setLastCheckedAt(now);
            return new PublicReconciliationClaim(
                    payment.getId(),
                    payment.getConnectionId(),
                    payment.getPaymentLinkId()
            );
        });

        if (claim == null) return;

        EzonePayConnectionEntity connection = connectionRepository.findById(claim.connectionId()).orElse(null);
        if (connection == null || connection.getMerchantId() == null
                || !connection.getMerchantId().equals(merchantId)) {
            return;
        }

        try {
            RemoteTransaction remote = firstSuccessfulTransaction(client.paymentLinkTransactions(
                    connectionService.apiKey(connection),
                    claim.paymentLinkId(),
                    1,
                    20
            ));
            if (remote == null) return;

            EzonePayPaymentEntity payment = paymentRepository.findById(claim.paymentId()).orElse(null);
            if (payment == null || payment.getStatus() == EzonePayPaymentStatus.Paid) return;
            verifyPaidTransaction(payment, remote);
            commitPaidTransaction(payment.getId(), remote);
        } catch (RuntimeException exception) {
            // A temporary provider failure must not break the customer's order page.
            // Store the failure for operations and allow the next poll, webhook, or
            // scheduled reconciliation to try again.
            recordCheckFailure(claim.paymentId(), exception);
            log.warn("Could not reconcile Ezone Pay payment {} from the customer return page: {}",
                    claim.paymentId(), exception.getClass().getSimpleName());
        }
    }

    public void processPaidEvent(Long connectionId, Long transactionId, String orderReference) {
        EzonePayConnectionEntity connection = connectionRepository.findById(connectionId)
                .orElseThrow(() -> internalFailure("EZONE_PAY_CONNECTION_MISSING", "The Ezone Pay connection no longer exists"));
        EzonePayPaymentEntity payment = orderReference == null
                ? paymentRepository.findByRemoteTransactionId(transactionId).orElseThrow(this::paymentNotFound)
                : paymentRepository.findByOrderReference(orderReference).orElseThrow(this::paymentNotFound);
        if (!payment.getConnectionId().equals(connectionId) || !payment.getMerchantId().equals(connection.getMerchantId())) {
            throw internalFailure("EZONE_PAY_PAYMENT_MERCHANT_MISMATCH", "The payment does not belong to this merchant connection");
        }

        JsonNode detail = EzonePayJson.unwrap(client.onlineTransaction(connectionService.apiKey(connection), transactionId));
        RemoteTransaction remote = parseTransaction(detail, transactionId);
        verifyPaidTransaction(payment, remote);
        commitPaidTransaction(payment.getId(), remote);
    }

    public EzonePayReconciliationResponse reconcileMerchant(Long merchantId) {
        EzonePayConnectionEntity connection = connectionService.requireConnection(merchantId);
        List<EzonePayPaymentEntity> payments = paymentRepository.findByMerchantIdAndStatusInOrderByCreatedAtAsc(
                merchantId,
                PENDING_STATUSES,
                PageRequest.of(0, Math.max(1, Math.min(properties.getReconciliationBatchSize(), 200)))
        );
        ReconciliationCounter counter = new ReconciliationCounter();
        for (EzonePayPaymentEntity payment : payments) {
            counter.inspected++;
            try {
                RemoteTransaction remote = null;
                if (payment.getPaymentLinkId() != null) {
                    JsonNode transactions = client.paymentLinkTransactions(
                            connectionService.apiKey(connection),
                            payment.getPaymentLinkId(),
                            1,
                            100
                    );
                    remote = firstSuccessfulTransaction(transactions);
                }
                if (remote != null) {
                    verifyPaidTransaction(payment, remote);
                    commitPaidTransaction(payment.getId(), remote);
                    counter.paid++;
                    continue;
                }
                if (payment.getExpiresAt().isBefore(Instant.now())) {
                    expirePayment(payment.getId(), connection);
                    counter.expired++;
                }
            } catch (RuntimeException exception) {
                counter.failed++;
                recordCheckFailure(payment.getId(), exception);
            }
        }
        connection.setLastReconciledAt(Instant.now());
        connectionRepository.save(connection);
        return new EzonePayReconciliationResponse(counter.inspected, counter.paid, counter.expired, counter.failed);
    }

    public EzonePayReconciliationResponse reconcilePendingBatch() {
        List<EzonePayPaymentEntity> payments = paymentRepository.findByStatusInOrderByCreatedAtAsc(
                PENDING_STATUSES,
                PageRequest.of(0, Math.max(1, Math.min(properties.getReconciliationBatchSize(), 200)))
        );
        int inspected = 0;
        int paid = 0;
        int expired = 0;
        int failed = 0;
        for (EzonePayPaymentEntity payment : payments) {
            inspected++;
            try {
                EzonePayConnectionEntity connection = connectionRepository.findById(payment.getConnectionId()).orElse(null);
                if (connection == null) continue;
                RemoteTransaction remote = null;
                if (payment.getPaymentLinkId() != null) {
                    remote = firstSuccessfulTransaction(client.paymentLinkTransactions(
                            connectionService.apiKey(connection), payment.getPaymentLinkId(), 1, 100
                    ));
                }
                if (remote != null) {
                    verifyPaidTransaction(payment, remote);
                    commitPaidTransaction(payment.getId(), remote);
                    paid++;
                    continue;
                }
                if (payment.getExpiresAt().isBefore(Instant.now())) {
                    expirePayment(payment.getId(), connection);
                    expired++;
                }
            } catch (RuntimeException exception) {
                failed++;
                recordCheckFailure(payment.getId(), exception);
            }
        }
        return new EzonePayReconciliationResponse(inspected, paid, expired, failed);
    }

    public void cancelRemotePaymentLinkForOrder(Long merchantId, Long orderId) {
        EzonePayPaymentEntity payment = paymentRepository.findByOrderIdAndMerchantId(orderId, merchantId).orElse(null);
        if (payment == null || payment.getStatus() == EzonePayPaymentStatus.Paid
                || payment.getStatus() == EzonePayPaymentStatus.Cancelled
                || payment.getStatus() == EzonePayPaymentStatus.Expired) return;
        EzonePayConnectionEntity connection = connectionRepository.findById(payment.getConnectionId()).orElse(null);
        if (connection != null && payment.getPaymentLinkId() != null) {
            try {
                client.deletePaymentLink(connectionService.apiKey(connection), payment.getPaymentLinkId());
            } catch (RuntimeException deleteFailure) {
                try {
                    client.togglePaymentLink(connectionService.apiKey(connection), payment.getPaymentLinkId());
                } catch (RuntimeException toggleFailure) {
                    log.warn("Could not disable Ezone Pay payment link for order {}", orderId);
                }
            }
        }
        transactionTemplate.executeWithoutResult(status -> paymentRepository.findByOrderIdAndMerchantIdForUpdate(orderId, merchantId)
                .ifPresent(value -> value.setStatus(EzonePayPaymentStatus.Cancelled)));
    }

    private PaymentPreparation preparePayment(
            MerchantEntity merchant,
            EzonePayConnectionEntity connection,
            Long orderId
    ) {
        OrderEntity order = orderRepository.findDetailsByIdAndMerchantIdForUpdate(orderId, merchant.getId())
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));
        order.getItems().size();
        if (order.getPaymentMethod() != PaymentMethod.EzonePay) {
            throw new IllegalStateException("The order is not an Ezone Pay order");
        }
        if (order.getOrderStatus() == OrderStatus.Cancelled || order.getPaymentStatus() != PaymentStatus.Pending) {
            throw new IllegalStateException("The order is not ready for online payment");
        }
        if (order.getSubtotal() == null || order.getSubtotal().signum() <= 0) {
            throw new EzonePayIntegrationException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "EZONE_PAY_AMOUNT_REQUIRED",
                    "Ezone Pay requires a product subtotal greater than zero"
            );
        }
        EzonePayPaymentEntity existing = paymentRepository.findByOrderId(orderId).orElse(null);
        if (existing != null && existing.getStatus() == EzonePayPaymentStatus.AwaitingPayment
                && existing.getPaymentLinkUrl() != null) {
            String recoveredPublicToken = cipher.newPublicToken();
            existing.setPublicStatusTokenHash(cipher.sha256(recoveredPublicToken));
            paymentRepository.saveAndFlush(existing);
            NameParts recoveredName = splitName(order.getCustomerName());
            return new PaymentPreparation(
                    existing.getId(), order.getId(), merchant.getId(), order.getCustomerName(),
                    recoveredName.firstName(), recoveredName.lastName(), order.getCustomerPhone(),
                    money(order.getSubtotal()), existing.getCurrency(), existing.getOrderReference(),
                    existing.getInternalReference(), existing.getExpiresAt(), recoveredPublicToken,
                    existing.getPaymentLinkUrl()
            );
        }

        String publicToken = cipher.newPublicToken();
        String reference = "PLATFORM-M" + merchant.getId() + "-O" + order.getId();
        EzonePayPaymentEntity payment = existing == null
                ? EzonePayPaymentEntity.builder()
                .merchantId(merchant.getId())
                .connectionId(connection.getId())
                .orderId(order.getId())
                .orderReference(reference)
                .internalReference(order.getId().toString())
                .amount(money(order.getSubtotal()))
                .currency(currency(merchant))
                .status(EzonePayPaymentStatus.Creating)
                .publicStatusTokenHash(cipher.sha256(publicToken))
                .expiresAt(Instant.now().plus(properties.getPaymentLinkTtl()))
                .attemptCount(1)
                .build()
                : existing;
        payment.setConnectionId(connection.getId());
        payment.setStatus(EzonePayPaymentStatus.Creating);
        payment.setAmount(money(order.getSubtotal()));
        payment.setCurrency(currency(merchant));
        payment.setPublicStatusTokenHash(cipher.sha256(publicToken));
        payment.setExpiresAt(Instant.now().plus(properties.getPaymentLinkTtl()));
        payment.setAttemptCount(payment.getAttemptCount() + (existing == null ? 0 : 1));
        payment.setLastErrorCode(null);
        payment.setLastErrorMessage(null);
        payment = paymentRepository.saveAndFlush(payment);

        NameParts name = splitName(order.getCustomerName());
        return new PaymentPreparation(
                payment.getId(),
                order.getId(),
                merchant.getId(),
                order.getCustomerName(),
                name.firstName(),
                name.lastName(),
                order.getCustomerPhone(),
                money(order.getSubtotal()),
                payment.getCurrency(),
                payment.getOrderReference(),
                payment.getInternalReference(),
                payment.getExpiresAt(),
                publicToken,
                null
        );
    }

    private Map<String, Object> paymentLinkPayload(
            String merchantSlug,
            PaymentPreparation preparation,
            EzonePayConnectionEntity connection,
            String orderAccessToken
    ) {
        Integer currencyId = properties.getCurrencyIds().get(preparation.currency().toUpperCase(Locale.ROOT));
        if (currencyId == null) {
            throw new EzonePayIntegrationException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "EZONE_PAY_UNSUPPORTED_CURRENCY",
                    "Ezone Pay currency mapping is not configured for " + preparation.currency()
            );
        }
        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("FirstName", preparation.firstName());
        customer.put("LastName", preparation.lastName());
        customer.put("PhoneNumber", preparation.phone());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("Title", "Order #" + preparation.orderId());
        payload.put("OrderReference", preparation.orderReference());
        payload.put("IsUniqueOrderReference", true);
        payload.put("InternalReference", preparation.internalReference());
        payload.put("Amount", preparation.amount());
        payload.put("Currency", currencyId);
        payload.put("Note", "Payment for products in order #" + preparation.orderId());
        payload.put("ExpiresAt", preparation.expiresAt().toString());
        payload.put("MaxUsageCount", 1);
        payload.put("Customer", customer);
        payload.put("ExcludedPaymentMethods", connectionService.excludedPaymentMethodIds(connection));
        payload.put("RedirectUrl", storefrontReturnUrl(
                merchantSlug,
                preparation.orderId(),
                preparation.publicToken(),
                orderAccessToken
        ));
        return payload;
    }

    private String storefrontReturnUrl(
            String merchantSlug,
            Long orderId,
            String paymentToken,
            String orderAccessToken
    ) {
        URI base = properties.getStorefrontBaseUrl();
        if (base == null || base.getScheme() == null || base.getHost() == null
                || !("https".equalsIgnoreCase(base.getScheme()) || "http".equalsIgnoreCase(base.getScheme()))) {
            throw internalFailure("EZONE_PAY_STOREFRONT_URL_NOT_CONFIGURED", "The storefront return URL is not configured");
        }
        String normalized = base.toString().replaceAll("/+$", "");
        String url = normalized + "/store/" + URLEncoder.encode(merchantSlug, StandardCharsets.UTF_8)
                + "/checkout/success?orderId=" + orderId + "&ezoneReturn=1";
        // Keep the order-access capability in the URL fragment. Fragments are not sent
        // to Ezone Pay, our HTTP server, or Referer headers, but they let customers reopen
        // their receipt and digital delivery page after leaving the immediate browser session.
        String fragment = "paymentToken=" + URLEncoder.encode(paymentToken, StandardCharsets.UTF_8);
        if (orderAccessToken != null && !orderAccessToken.isBlank()) {
            fragment += "&access=" + URLEncoder.encode(orderAccessToken, StandardCharsets.UTF_8);
        }
        return url + "#" + fragment;
    }

    private CreatedRemoteLink parseCreatedLink(JsonNode root) {
        JsonNode value = EzonePayJson.unwrap(root);
        String id = EzonePayJson.text(value, "Id", "id", "PaymentLinkId", "paymentLinkId");
        String url = EzonePayJson.text(value, "Link", "link", "Url", "url", "PaymentLink", "paymentLink");
        if (id == null || url == null) {
            throw new EzonePayIntegrationException(
                    HttpStatus.BAD_GATEWAY,
                    "EZONE_PAY_INVALID_PAYMENT_LINK_RESPONSE",
                    "Ezone Pay did not return a payment link ID and URL"
            );
        }
        URI parsed;
        try {
            parsed = URI.create(url);
        } catch (IllegalArgumentException exception) {
            throw invalidPaymentLinkUrl();
        }
        if (!"https".equalsIgnoreCase(parsed.getScheme()) || parsed.getHost() == null || parsed.getUserInfo() != null) {
            throw invalidPaymentLinkUrl();
        }
        return new CreatedRemoteLink(id, parsed.toString());
    }

    private void storeCreatedLink(Long paymentId, CreatedRemoteLink remote) {
        EzonePayPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId).orElseThrow(this::paymentNotFound);
        payment.setPaymentLinkId(remote.id());
        payment.setPaymentLinkUrl(remote.url());
        payment.setStatus(EzonePayPaymentStatus.AwaitingPayment);
        payment.setLastCheckedAt(Instant.now());
    }

    private void failInitialization(Long paymentId, String code, String message) {
        EzonePayPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId).orElse(null);
        if (payment == null || payment.getStatus() == EzonePayPaymentStatus.Paid) return;
        payment.setStatus(EzonePayPaymentStatus.Failed);
        payment.setLastErrorCode(truncate(code, 100));
        payment.setLastErrorMessage(truncate(message, 500));
        OrderEntity order = orderRepository.findDetailsByIdAndMerchantIdForUpdate(payment.getOrderId(), payment.getMerchantId()).orElse(null);
        if (order != null && order.getOrderStatus() != OrderStatus.Cancelled && order.getPaymentStatus() != PaymentStatus.Paid) {
            restoreInventory(order);
            order.setOrderStatus(OrderStatus.Cancelled);
            order.setPaymentStatus(PaymentStatus.Failed);
            notificationService.paymentStatusChanged(order, PaymentStatus.Failed);
            notificationService.orderStatusChanged(order, OrderStatus.Cancelled);
            sendPaymentEmail(order, PaymentStatus.Failed);
            sendOrderEmail(order, OrderStatus.Cancelled);
            erpNextOrderSyncQueue.enqueueCancel(order);
        }
    }

    private void expirePayment(Long paymentId, EzonePayConnectionEntity connection) {
        EzonePayPaymentEntity snapshot = paymentRepository.findById(paymentId).orElse(null);
        if (snapshot == null || !PENDING_STATUSES.contains(snapshot.getStatus())) return;
        if (snapshot.getPaymentLinkId() != null) {
            try {
                client.deletePaymentLink(connectionService.apiKey(connection), snapshot.getPaymentLinkId());
            } catch (RuntimeException exception) {
                log.warn("Could not delete an expired Ezone Pay payment link");
            }
        }
        transactionTemplate.executeWithoutResult(status -> {
            EzonePayPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId).orElse(null);
            if (payment == null || !PENDING_STATUSES.contains(payment.getStatus())) return;
            payment.setStatus(EzonePayPaymentStatus.Expired);
            payment.setLastCheckedAt(Instant.now());
            OrderEntity order = orderRepository.findDetailsByIdAndMerchantIdForUpdate(payment.getOrderId(), payment.getMerchantId()).orElse(null);
            if (order != null && order.getOrderStatus() != OrderStatus.Cancelled && order.getPaymentStatus() == PaymentStatus.Pending) {
                restoreInventory(order);
                order.setOrderStatus(OrderStatus.Cancelled);
                order.setPaymentStatus(PaymentStatus.Cancelled);
                notificationService.orderStatusChanged(order, OrderStatus.Cancelled);
                erpNextOrderSyncQueue.enqueueCancel(order);
            }
        });
    }

    private void verifyPaidTransaction(EzonePayPaymentEntity payment, RemoteTransaction remote) {
        if (!remote.paid()) {
            throw internalFailure("EZONE_PAY_TRANSACTION_NOT_PAID", "Ezone Pay has not confirmed this transaction as paid");
        }
        if (remote.id() == null || remote.id() <= 0) {
            requireManualVerification(
                    payment.getId(),
                    remote,
                    "EZONE_PAY_INVALID_TRANSACTION",
                    "Ezone Pay returned an invalid transaction identifier"
            );
            throw internalFailure("EZONE_PAY_INVALID_TRANSACTION", "Ezone Pay returned an invalid transaction identifier");
        }
        if (remote.amount() == null || money(remote.amount()).compareTo(money(payment.getAmount())) != 0) {
            requireManualVerification(
                    payment.getId(),
                    remote,
                    "EZONE_PAY_AMOUNT_MISMATCH",
                    "The Ezone Pay transaction amount does not match the order product total"
            );
            throw internalFailure("EZONE_PAY_AMOUNT_MISMATCH", "The Ezone Pay transaction amount does not match the order product total");
        }
    }

    private void requireManualVerification(
            Long paymentId,
            RemoteTransaction remote,
            String errorCode,
            String errorMessage
    ) {
        transactionTemplate.executeWithoutResult(status -> paymentRepository.findByIdForUpdate(paymentId).ifPresent(payment -> {
            payment.setStatus(EzonePayPaymentStatus.VerificationRequired);
            if (remote.id() != null && remote.id() > 0) payment.setRemoteTransactionId(remote.id());
            payment.setRemotePaymentMethod(truncate(remote.paymentMethod(), 120));
            payment.setCommission(remote.commission() == null ? null : money(remote.commission()));
            payment.setPaidAt(remote.paidAt());
            payment.setLastCheckedAt(Instant.now());
            payment.setLastErrorCode(truncate(errorCode, 100));
            payment.setLastErrorMessage(truncate(errorMessage, 500));
            orderRepository.findDetailsByIdAndMerchantIdForUpdate(payment.getOrderId(), payment.getMerchantId())
                    .ifPresent(order -> {
                        if (order.getPaymentStatus() != PaymentStatus.AwaitingReview) {
                            order.setPaymentStatus(PaymentStatus.AwaitingReview);
                            notificationService.paymentStatusChanged(order, PaymentStatus.AwaitingReview);
                        }
                    });
        }));
    }

    private void commitPaidTransaction(Long paymentId, RemoteTransaction remote) {
        MarkPaidOutcome outcome = transactionTemplate.execute(status -> markPaid(paymentId, remote));
        if (outcome == null) {
            throw internalFailure("EZONE_PAY_PAYMENT_UPDATE_FAILED", "The Ezone Pay payment could not be updated");
        }
        if (outcome == MarkPaidOutcome.CancelledOrderRequiresReview) {
            throw internalFailure("EZONE_PAY_PAID_CANCELLED_ORDER", "A payment was received for a cancelled order");
        }
        if (outcome == MarkPaidOutcome.PaymentMethodRequiresReview) {
            throw internalFailure("EZONE_PAY_ORDER_METHOD_MISMATCH", "The order is not configured for Ezone Pay");
        }
    }

    private MarkPaidOutcome markPaid(Long paymentId, RemoteTransaction remote) {
        EzonePayPaymentEntity payment = paymentRepository.findByIdForUpdate(paymentId).orElseThrow(this::paymentNotFound);
        if (payment.getStatus() == EzonePayPaymentStatus.Paid) {
            orderRepository.findDetailsByIdAndMerchantIdForUpdate(payment.getOrderId(), payment.getMerchantId())
                    .filter(order -> order.getPaymentStatus() == PaymentStatus.Paid)
                    .ifPresent(digitalOrderFulfillmentService::fulfillPaidOrder);
            return MarkPaidOutcome.Paid;
        }
        OrderEntity order = orderRepository.findDetailsByIdAndMerchantIdForUpdate(payment.getOrderId(), payment.getMerchantId())
                .orElseThrow(() -> new OrderNotFoundException("Order not found"));
        if (order.getOrderStatus() == OrderStatus.Cancelled) {
            payment.setStatus(EzonePayPaymentStatus.VerificationRequired);
            payment.setRemoteTransactionId(remote.id());
            payment.setRemotePaymentMethod(truncate(remote.paymentMethod(), 120));
            payment.setCommission(remote.commission() == null ? null : money(remote.commission()));
            payment.setPaidAt(remote.paidAt() == null ? Instant.now() : remote.paidAt());
            payment.setLastCheckedAt(Instant.now());
            payment.setLastErrorCode("EZONE_PAY_PAID_CANCELLED_ORDER");
            payment.setLastErrorMessage("A payment was received for a cancelled order and requires manual resolution");
            if (order.getPaymentStatus() != PaymentStatus.AwaitingReview) {
                order.setPaymentStatus(PaymentStatus.AwaitingReview);
                notificationService.paymentStatusChanged(order, PaymentStatus.AwaitingReview);
            }
            return MarkPaidOutcome.CancelledOrderRequiresReview;
        }
        if (order.getPaymentMethod() != PaymentMethod.EzonePay) {
            payment.setStatus(EzonePayPaymentStatus.VerificationRequired);
            payment.setRemoteTransactionId(remote.id());
            payment.setLastCheckedAt(Instant.now());
            payment.setLastErrorCode("EZONE_PAY_ORDER_METHOD_MISMATCH");
            payment.setLastErrorMessage("The order is not configured for Ezone Pay");
            if (order.getPaymentStatus() != PaymentStatus.AwaitingReview) {
                order.setPaymentStatus(PaymentStatus.AwaitingReview);
                notificationService.paymentStatusChanged(order, PaymentStatus.AwaitingReview);
            }
            return MarkPaidOutcome.PaymentMethodRequiresReview;
        }
        payment.setStatus(EzonePayPaymentStatus.Paid);
        payment.setRemoteTransactionId(remote.id());
        payment.setRemotePaymentMethod(truncate(remote.paymentMethod(), 120));
        payment.setCommission(remote.commission() == null ? null : money(remote.commission()));
        payment.setPaidAt(remote.paidAt() == null ? Instant.now() : remote.paidAt());
        payment.setLastCheckedAt(Instant.now());
        payment.setLastErrorCode(null);
        payment.setLastErrorMessage(null);

        if (order.getPaymentStatus() != PaymentStatus.Paid) {
            order.setPaymentStatus(PaymentStatus.Paid);
            order.setPaidAt(payment.getPaidAt());
            notificationService.paymentStatusChanged(order, PaymentStatus.Paid);
            sendPaymentEmail(order, PaymentStatus.Paid);
            OrderStatus statusBeforeFulfillment = order.getOrderStatus();
            digitalOrderFulfillmentService.fulfillPaidOrder(order);
            if (statusBeforeFulfillment != OrderStatus.Completed && order.getOrderStatus() == OrderStatus.Completed) {
                sendOrderEmail(order, OrderStatus.Completed);
            }
            erpNextOrderSyncQueue.enqueueInvoice(order);
        }
        return MarkPaidOutcome.Paid;
    }

    private void sendPaymentEmail(OrderEntity order, PaymentStatus status) {
        try {
            MerchantEntity merchant = merchantRepository.findById(order.getMerchantId()).orElse(null);
            if (merchant == null) return;
            customerDeliveryEmailService.sendPaymentStatusUpdate(
                    order, merchant.getName(), merchant.getSlug(), orderAccessLinkService.issue(order), status
            );
        } catch (RuntimeException exception) {
            // Provider confirmation must not be retried or rolled back because SMTP is unavailable.
            log.warn("A customer payment-status email could not be delivered");
        }
    }

    private void sendOrderEmail(OrderEntity order, OrderStatus status) {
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

    private RemoteTransaction parseTransaction(JsonNode node, Long fallbackId) {
        Long id = EzonePayJson.longValue(node, "Id", "id", "TransactionId", "transactionId");
        BigDecimal amount = EzonePayJson.decimal(node, "Amount", "amount", "AmountPaid", "amountPaid");
        BigDecimal commission = EzonePayJson.decimal(node, "Commission", "commission", "Comission", "comission");
        String status = EzonePayJson.text(node, "StatusName", "statusName", "StatusText", "statusText", "Status", "status");
        Instant paidAt = EzonePayJson.instant(node, "PaidUtc", "paidUtc", "PaidAt", "paidAt");
        String method = EzonePayJson.text(node, "PaymentMethod", "paymentMethod", "PaymentMethodName", "paymentMethodName");
        boolean paid = paidAt != null || (status != null && normalizedPaidStatus(status));
        return new RemoteTransaction(id == null ? fallbackId : id, amount, commission, method, paidAt, paid);
    }

    private RemoteTransaction firstSuccessfulTransaction(JsonNode root) {
        for (JsonNode item : EzonePayJson.items(root)) {
            Long id = EzonePayJson.longValue(item, "Id", "id", "TransactionId", "transactionId");
            if (id == null) {
                continue;
            }
            // A payment-link list can include pending, failed and reversed attempts.
            // Never infer payment success from the presence of an ID and amount.
            RemoteTransaction transaction = parseTransaction(item, id);
            if (transaction.paid()) {
                return transaction;
            }
        }
        return null;
    }

    private boolean normalizedPaidStatus(String value) {
        String normalized = value.trim().replaceAll("[\\s_-]+", "").toLowerCase(Locale.ROOT);
        return normalized.equals("paid") || normalized.equals("completed") || normalized.equals("successful")
                || normalized.equals("success") || normalized.equals("مدفوع") || normalized.equals("مكتمل") || normalized.equals("ناجح");
    }

    private void recordCheckFailure(Long paymentId, RuntimeException exception) {
        transactionTemplate.executeWithoutResult(status -> paymentRepository.findByIdForUpdate(paymentId).ifPresent(payment -> {
            payment.setLastCheckedAt(Instant.now());
            payment.setLastErrorCode(exception instanceof EzonePayIntegrationException integration
                    ? truncate(integration.getErrorCode(), 100)
                    : "EZONE_PAY_RECONCILIATION_FAILED");
            payment.setLastErrorMessage("Ezone Pay status reconciliation failed");
        }));
    }

    private void restoreInventory(OrderEntity order) {
        Collection<Long> productIds = order.getItems().stream().map(OrderItemEntity::getProductId).collect(Collectors.toSet());
        List<ProductEntity> products = productRepository.findAllByMerchantIdAndIdInForUpdate(order.getMerchantId(), productIds);
        Map<Long, ProductEntity> byId = products.stream().collect(Collectors.toMap(ProductEntity::getId, Function.identity()));
        for (OrderItemEntity item : order.getItems()) {
            ProductEntity product = byId.get(item.getProductId());
            if (product == null) {
                throw new IllegalStateException("A product required for inventory restoration no longer exists");
            }
            if (product.getProductType() != ProductType.Digital) {
                product.setStockQuantity(product.getStockQuantity() + item.getQuantity());
                if (item.getColorHex() != null && product.getColors() != null) {
                    product.getColors().stream()
                            .filter(color -> item.getColorHex().equals(color.getHex()))
                            .findFirst()
                            .ifPresent(color -> color.setStockQuantity(
                                    Math.addExact(color.getStockQuantity(), item.getQuantity())
                            ));
                }
            }
        }
        digitalInventoryService.releaseForCancelledOrder(order, byId);
    }

    private MerchantEntity resolvePublishedMerchant(String merchantSlug) {
        String normalized = merchantSlug == null ? "" : merchantSlug.trim().toLowerCase(Locale.ROOT);
        if (normalized.isBlank() || normalized.length() > 180 || !normalized.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) throw notFound();
        MerchantEntity merchant = merchantRepository.findBySlugIgnoreCase(normalized).orElseThrow(this::notFound);
        if (!merchantSubscriptionService.isStorefrontAccessAllowed(merchant.getId())) throw notFound();
        if (storefrontRepository.findByMerchantId(merchant.getId())
                .filter(storefront -> storefront.getStatus() == StorefrontStatus.Published).isEmpty()) throw notFound();
        return merchant;
    }

    private String currency(MerchantEntity merchant) {
        String value = merchant.getCurrencyCode();
        if (value == null || !value.trim().toUpperCase(Locale.ROOT).matches("[A-Z]{3}")) return "LYD";
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private NameParts splitName(String fullName) {
        String normalized = fullName == null ? "" : fullName.trim().replaceAll("\\s+", " ");
        int split = normalized.indexOf(' ');
        if (split < 1) return new NameParts(normalized.isBlank() ? "Customer" : normalized, "Customer");
        return new NameParts(normalized.substring(0, split), normalized.substring(split + 1));
    }

    private BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private String publicMessage(EzonePayPaymentStatus status) {
        return switch (status) {
            case Paid -> "Payment confirmed";
            case AwaitingPayment, Creating -> "Payment confirmation is pending";
            case Expired -> "The payment link expired";
            case Cancelled -> "The payment was cancelled";
            case Failed -> "The payment could not be completed";
            case VerificationRequired -> "The payment requires manual verification";
        };
    }

    private boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) return false;
        return java.security.MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.substring(0, Math.min(value.length(), max));
    }

    private EzonePayIntegrationException invalidPaymentLinkUrl() {
        return new EzonePayIntegrationException(HttpStatus.BAD_GATEWAY, "EZONE_PAY_INVALID_PAYMENT_LINK_URL", "Ezone Pay returned an invalid payment URL");
    }

    private EzonePayIntegrationException notFound() {
        return new EzonePayIntegrationException(HttpStatus.NOT_FOUND, "EZONE_PAY_PAYMENT_NOT_FOUND", "Payment information was not found");
    }

    private EzonePayIntegrationException paymentNotFound() {
        return internalFailure("EZONE_PAY_PAYMENT_NOT_FOUND", "The Ezone Pay payment record was not found");
    }

    private EzonePayIntegrationException internalFailure(String code, String message) {
        return new EzonePayIntegrationException(HttpStatus.BAD_GATEWAY, code, message);
    }

    public record CreatedPayment(String redirectUrl, String publicToken) {
    }

    private record CreatedRemoteLink(String id, String url) {
    }

    private record NameParts(String firstName, String lastName) {
    }

    private record PaymentPreparation(
            Long paymentId,
            Long orderId,
            Long merchantId,
            String customerName,
            String firstName,
            String lastName,
            String phone,
            BigDecimal amount,
            String currency,
            String orderReference,
            String internalReference,
            Instant expiresAt,
            String publicToken,
            String existingRedirectUrl
    ) {
    }

    private record PublicReconciliationClaim(
            Long paymentId,
            Long connectionId,
            String paymentLinkId
    ) {
    }

    private record RemoteTransaction(
            Long id,
            BigDecimal amount,
            BigDecimal commission,
            String paymentMethod,
            Instant paidAt,
            boolean paid
    ) {
    }

    private enum MarkPaidOutcome {
        Paid,
        CancelledOrderRequiresReview,
        PaymentMethodRequiresReview
    }

    private static final class ReconciliationCounter {
        private int inspected;
        private int paid;
        private int expired;
        private int failed;
    }
}
