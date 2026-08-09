package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import com.platform.name.Buisness.Exceptions.Order.OrderNotFoundException;
import com.platform.name.Buisness.Notification.MerchantNotificationService;
import com.platform.name.Buisness.Order.OrderConverter;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentCreationStatus;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilApiResponse;
import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Persistence.Entity.Integration.ErpNext.DarbAssabil.*;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;
import com.platform.name.Persistence.Entity.Order.OrderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
public class DarbAssabilShipmentService {
    private static final String PROVIDER = "DARB_ASSABIL";
    private static final String BANK_TRANSFER_NOTE = "الدفع عن طريق تحويل مصرفي. يتم تحصيل رسوم التوصيل فقط.";
    private static final String EZONE_PAY_NOTE = "تم دفع قيمة المنتجات إلكترونيًا عن طريق إيزون باي. يتم تحصيل رسوم التوصيل فقط.";

    private final DarbAssabilMerchantAccessService accessService;
    private final DarbAssabilConnectionService connectionService;
    private final DarbAssabilConnectionStore connectionStore;
    private final DarbAssabilClient client;
    private final OrderRepository orderRepository;
    private final DarbAssabilShipmentRepository shipmentRepository;
    private final MerchantNotificationService notificationService;

    public DarbAssabilShipmentService(
            DarbAssabilMerchantAccessService accessService,
            DarbAssabilConnectionService connectionService,
            DarbAssabilConnectionStore connectionStore,
            DarbAssabilClient client,
            OrderRepository orderRepository,
            DarbAssabilShipmentRepository shipmentRepository,
            MerchantNotificationService notificationService
    ) {
        this.accessService = accessService;
        this.connectionService = connectionService;
        this.connectionStore = connectionStore;
        this.client = client;
        this.orderRepository = orderRepository;
        this.shipmentRepository = shipmentRepository;
        this.notificationService = notificationService;
    }

    @Transactional(noRollbackFor = DarbAssabilIntegrationException.class)
    public Order createForOrder(Long merchantId, Long orderId, String authProviderSubject) {
        accessService.requireIntegrationAdministrator(merchantId, authProviderSubject);
        return dispatchForOrder(merchantId, orderId);
    }

    @Transactional(noRollbackFor = DarbAssabilIntegrationException.class)
    public Order dispatchForOrder(Long merchantId, Long orderId) {

        OrderEntity order = orderRepository
                .findDetailsByIdAndMerchantIdForUpdate(
                        orderId,
                        merchantId
                )
                .orElseThrow(() ->
                        new OrderNotFoundException(
                                "Order not found"
                        )
                );

        /*
         * The order row is locked before checking the shipment record. This
         * preserves duplicate protection without using the Hibernate fetch
         * join that caused UnknownTableReferenceException.
         */
        DarbAssabilShipmentEntity existing =
                shipmentRepository
                        .findByOrder_Id(orderId)
                        .orElse(null);

        order.setDarbAssabilShipment(existing);

        /*
         * Initialize order items while the transaction is open. The shipment
         * payload and converter both need the immutable order-item snapshots.
         */
        order.getItems().size();
        if (existing != null && existing.getStatus() == DarbAssabilShipmentCreationStatus.Created) {
            return OrderConverter.converToOrder(order);
        }

        validateOrder(order);

        DarbAssabilConnectionEntity connection = connectionService.requireConnection(merchantId);
        DarbAssabilCredentials credentials = connectionStore.credentials(connection);

        DarbAssabilShipmentEntity shipment = existing == null
                ? DarbAssabilShipmentEntity.builder()
                .merchantId(merchantId)
                .order(order)
                .status(DarbAssabilShipmentCreationStatus.Creating)
                .attemptCount(0)
                .build()
                : existing;

        shipment.setStatus(DarbAssabilShipmentCreationStatus.Creating);
        shipment.setAttemptCount((shipment.getAttemptCount() == null ? 0 : shipment.getAttemptCount()) + 1);
        shipment.setLastErrorCode(null);
        shipment.setLastErrorMessage(null);
        shipment = shipmentRepository.saveAndFlush(shipment);
        order.setDarbAssabilShipment(shipment);

        try {
            if (blank(shipment.getRemoteContactId())) {
                DarbAssabilApiResponse contactResponse = client.createContact(
                        credentials,
                        contactPayload(order)
                );
                shipment.setRemoteContactId(requiredText(
                        contactResponse.data(),
                        "_id",
                        "DARB_ASSABIL_INVALID_CONTACT_RESPONSE",
                        "Darb Assabil did not return a contact ID"
                ));
                shipmentRepository.saveAndFlush(shipment);
            }

            DarbAssabilApiResponse response = client.createLocalShipment(
                    credentials,
                    shipmentPayload(order, shipment.getRemoteContactId())
            );

            JsonNode data = response.data();
            shipment.setRemoteShipmentId(requiredText(
                    data,
                    "_id",
                    "DARB_ASSABIL_INVALID_SHIPMENT_RESPONSE",
                    "Darb Assabil did not return a shipment ID"
            ));
            shipment.setRemoteReference(optionalText(data, "reference"));
            shipment.setRemoteStatus(Optional.ofNullable(optionalText(data, "status")).orElse("pending"));
            shipment.setStatus(DarbAssabilShipmentCreationStatus.Created);
            shipment.setLastErrorCode(null);
            shipment.setLastErrorMessage(null);
            shipmentRepository.save(shipment);
            notificationService.darbShipmentCreated(
                    order,
                    shipment.getRemoteStatus()
            );

            if (order.getOrderStatus() == OrderStatus.Pending) {
                order.setOrderStatus(OrderStatus.Confirmed);
                notificationService.orderStatusChanged(
                        order,
                        OrderStatus.Confirmed
                );
            }
            orderRepository.save(order);
            return OrderConverter.converToOrder(order);
        } catch (DarbAssabilIntegrationException exception) {
            shipment.setStatus(DarbAssabilShipmentCreationStatus.Failed);
            shipment.setLastErrorCode(truncate(exception.getErrorCode(), 120));
            shipment.setLastErrorMessage(truncate(exception.getReason(), 500));
            shipmentRepository.save(shipment);
            notificationService.darbShipmentFailed(order);
            throw exception;
        }
    }

    /**
     * Stores dispatch intent in the database. Remote network I/O is performed later by the
     * bounded worker so payment approval never holds a database transaction open.
     */
    @Transactional
    public void queueForEligibleOrder(OrderEntity order) {
        if (order == null || !PROVIDER.equalsIgnoreCase(order.getShippingProvider())) return;
        if (order.getOrderStatus() == OrderStatus.Cancelled || order.getOrderStatus() == OrderStatus.Completed) return;
        if ((order.getPaymentMethod() == PaymentMethod.BankTransfer || order.getPaymentMethod() == PaymentMethod.EzonePay)
                && order.getPaymentStatus() != PaymentStatus.Paid) return;
        DarbAssabilShipmentEntity shipment = shipmentRepository.findByOrder_Id(order.getId()).orElse(null);
        if (shipment != null && shipment.getStatus() == DarbAssabilShipmentCreationStatus.Created) return;
        if (shipment == null) {
            shipment = DarbAssabilShipmentEntity.builder()
                    .merchantId(order.getMerchantId())
                    .order(order)
                    .status(DarbAssabilShipmentCreationStatus.Creating)
                    .attemptCount(0)
                    .build();
        } else {
            shipment.setStatus(DarbAssabilShipmentCreationStatus.Creating);
            shipment.setLastErrorCode(null);
            shipment.setLastErrorMessage(null);
        }
        shipmentRepository.save(shipment);
        order.setDarbAssabilShipment(shipment);
    }

    // Kept as an explicit maintenance operation only. Shipment dispatch is merchant-triggered;
    // a payment update must never create a remote shipment by itself.
    public void dispatchQueuedShipments() {
        List<DarbAssabilShipmentEntity> candidates = new ArrayList<>();
        candidates.addAll(shipmentRepository.findTop20ByStatusAndAttemptCountLessThanOrderByUpdatedAtAsc(
                DarbAssabilShipmentCreationStatus.Creating, 5
        ));
        candidates.addAll(shipmentRepository.findTop20ByStatusAndAttemptCountLessThanOrderByUpdatedAtAsc(
                DarbAssabilShipmentCreationStatus.Failed, 5
        ));
        candidates.stream().limit(20).forEach(shipment -> {
            try {
                dispatchForOrder(shipment.getMerchantId(), shipment.getOrder().getId());
            } catch (DarbAssabilIntegrationException ignored) {
                // The service persists a redacted error and leaves the shipment retryable.
            } catch (RuntimeException ignored) {
                // A transient database or provider error is retried by the next bounded run.
            }
        });
    }

    @Transactional(noRollbackFor = DarbAssabilIntegrationException.class)
    public Order syncForOrder(
            Long merchantId,
            Long orderId,
            String authProviderSubject
    ) {
        accessService.requireIntegrationAdministrator(
                merchantId,
                authProviderSubject
        );

        OrderEntity order =
                loadOrderForShipmentOperation(
                        merchantId,
                        orderId
                );

        DarbAssabilShipmentEntity shipment =
                requireCreatedShipment(order);
        String previousRemoteStatus = shipment.getRemoteStatus();

        DarbAssabilConnectionEntity connection =
                connectionService.requireConnection(
                        merchantId
                );

        DarbAssabilCredentials credentials =
                connectionStore.credentials(connection);

        try {
            DarbAssabilApiResponse response =
                    client.getLocalShipment(
                            credentials,
                            shipment.getRemoteShipmentId()
                    );

            JsonNode remoteShipment =
                    findRemoteShipment(
                            response.data(),
                            shipment.getRemoteShipmentId()
                    );

            if (remoteShipment == null) {
                shipment.setRemoteStatus("deleted");
            } else {
                String status =
                        optionalText(
                                remoteShipment,
                                "status"
                        );

                if (status != null) {
                    shipment.setRemoteStatus(
                            normalizeRemoteStatus(status)
                    );
                }

                String reference =
                        optionalText(
                                remoteShipment,
                                "reference"
                        );

                if (reference != null) {
                    shipment.setRemoteReference(reference);
                }
            }

            shipment.setLastErrorCode(null);
            shipment.setLastErrorMessage(null);
            shipmentRepository.save(shipment);

            if (!Objects.equals(
                    previousRemoteStatus,
                    shipment.getRemoteStatus()
            )) {
                notificationService.darbStatusChanged(
                        order,
                        shipment.getRemoteStatus()
                );
            }

            return OrderConverter.converToOrder(order);
        } catch (
                DarbAssabilIntegrationException exception
        ) {
            saveOperationError(shipment, exception);
            throw exception;
        }
    }

    @Transactional(noRollbackFor = DarbAssabilIntegrationException.class)
    public Order cancelRemoteForOrderIfPresent(
            Long merchantId,
            Long orderId,
            String authProviderSubject
    ) {
        accessService.requireIntegrationAdministrator(
                merchantId,
                authProviderSubject
        );

        OrderEntity order =
                loadOrderForShipmentOperation(
                        merchantId,
                        orderId
                );

        DarbAssabilShipmentEntity shipment =
                order.getDarbAssabilShipment();
        String previousRemoteStatus = shipment == null
                ? null
                : shipment.getRemoteStatus();

        if (
                shipment == null ||
                        shipment.getStatus() !=
                                DarbAssabilShipmentCreationStatus.Created ||
                        blank(shipment.getRemoteShipmentId())
        ) {
            return OrderConverter.converToOrder(order);
        }

        if (remoteCancellationFinished(shipment.getRemoteStatus())) {
            return OrderConverter.converToOrder(order);
        }

        DarbAssabilConnectionEntity connection =
                connectionService.requireConnection(
                        merchantId
                );

        DarbAssabilCredentials credentials =
                connectionStore.credentials(connection);

        try {
            DarbAssabilApiResponse current =
                    client.getLocalShipment(
                            credentials,
                            shipment.getRemoteShipmentId()
                    );

            JsonNode remoteShipment =
                    findRemoteShipment(
                            current.data(),
                            shipment.getRemoteShipmentId()
                    );

            if (remoteShipment == null) {
                shipment.setRemoteStatus("deleted");
                shipment.setLastErrorCode(null);
                shipment.setLastErrorMessage(null);
                shipmentRepository.save(shipment);

                if (!Objects.equals(
                        previousRemoteStatus,
                        shipment.getRemoteStatus()
                )) {
                    notificationService.darbStatusChanged(
                            order,
                            shipment.getRemoteStatus()
                    );
                }

                return OrderConverter.converToOrder(order);
            }

            String currentStatus =
                    optionalText(
                            remoteShipment,
                            "status"
                    );

            if (currentStatus != null) {
                shipment.setRemoteStatus(
                        normalizeRemoteStatus(currentStatus)
                );
            }

            if (remoteCancellationFinished(shipment.getRemoteStatus())) {
                shipment.setLastErrorCode(null);
                shipment.setLastErrorMessage(null);
                shipmentRepository.save(shipment);

                if (!Objects.equals(
                        previousRemoteStatus,
                        shipment.getRemoteStatus()
                )) {
                    notificationService.darbStatusChanged(
                            order,
                            shipment.getRemoteStatus()
                    );
                }

                return OrderConverter.converToOrder(order);
            }

            client.deleteLocalShipment(
                    credentials,
                    shipment.getRemoteShipmentId()
            );

            shipment.setRemoteStatus("cancelled");
            shipment.setLastErrorCode(null);
            shipment.setLastErrorMessage(null);
            shipmentRepository.save(shipment);
            notificationService.darbStatusChanged(
                    order,
                    shipment.getRemoteStatus()
            );

            return OrderConverter.converToOrder(order);
        } catch (
                DarbAssabilIntegrationException exception
        ) {
            saveOperationError(shipment, exception);
            throw exception;
        }
    }

    private OrderEntity loadOrderForShipmentOperation(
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

        order.setDarbAssabilShipment(
                shipmentRepository
                        .findByOrder_Id(orderId)
                        .orElse(null)
        );

        return order;
    }

    private DarbAssabilShipmentEntity requireCreatedShipment(
            OrderEntity order
    ) {
        DarbAssabilShipmentEntity shipment =
                order.getDarbAssabilShipment();

        if (
                shipment == null ||
                        shipment.getStatus() !=
                                DarbAssabilShipmentCreationStatus.Created ||
                        blank(shipment.getRemoteShipmentId())
        ) {
            throw invalid(
                    "This order does not have a created Darb Assabil shipment"
            );
        }

        return shipment;
    }

    private JsonNode findRemoteShipment(
            JsonNode data,
            String remoteShipmentId
    ) {
        if (
                data == null ||
                        data.isNull()
        ) {
            return null;
        }

        if (
                data.isObject() &&
                        data.has("results") &&
                        data.get("results").isArray()
        ) {
            JsonNode results = data.get("results");

            for (JsonNode candidate : results) {
                String id =
                        optionalText(
                                candidate,
                                "_id"
                        );

                if (
                        id != null &&
                                id.equals(remoteShipmentId)
                ) {
                    return candidate;
                }
            }

            // A list response is not proof that this order's shipment was found.
            // Falling back to the first entry could attach another customer's
            // shipment status to this order.
            return null;
        }

        if (
                data.isObject() &&
                        data.has("status")
        ) {
            return data;
        }

        return null;
    }

    private String normalizeRemoteStatus(
            String value
    ) {
        return required(
                value,
                "Darb Assabil shipment status is missing"
        )
                .toLowerCase(Locale.ROOT)
                .replace('_', '-')
                .replace(' ', '-');
    }

    private boolean remoteCancellationFinished(
            String value
    ) {
        String normalized = trim(value);

        if (normalized == null) {
            return false;
        }

        normalized =
                normalized.toLowerCase(Locale.ROOT);

        return normalized.equals("cancelled") ||
                normalized.equals("cancel-confirmed") ||
                normalized.equals("deleted");
    }

    private void saveOperationError(
            DarbAssabilShipmentEntity shipment,
            DarbAssabilIntegrationException exception
    ) {
        shipment.setLastErrorCode(
                truncate(
                        exception.getErrorCode(),
                        120
                )
        );
        shipment.setLastErrorMessage(
                truncate(
                        exception.getReason(),
                        500
                )
        );
        shipmentRepository.save(shipment);
    }

    private void validateOrder(OrderEntity order) {
        if (!PROVIDER.equalsIgnoreCase(order.getShippingProvider())) {
            throw invalid("This order was not placed with Darb Assabil delivery");
        }
        if (order.getOrderStatus() == OrderStatus.Cancelled || order.getOrderStatus() == OrderStatus.Completed) {
            throw invalid("A cancelled or completed order cannot be sent to Darb Assabil");
        }
        if (order.getPaymentMethod() == PaymentMethod.BankTransfer
                && order.getPaymentStatus() != PaymentStatus.Paid) {
            throw invalid(
                    "A bank transfer order can be sent only after it is marked as paid"
            );
        }
        if (order.getPaymentMethod() == PaymentMethod.EzonePay
                && order.getPaymentStatus() != PaymentStatus.Paid) {
            throw invalid("An Ezone Pay order can be shipped only after the online product payment is confirmed");
        }
        if (order.getPaymentStatus() == PaymentStatus.Cancelled
                || order.getPaymentStatus() == PaymentStatus.Refunded
                || order.getPaymentStatus() == PaymentStatus.Failed) {
            throw invalid("An order without an active payment cannot be sent to Darb Assabil");
        }
        required(order.getShippingServiceId(), "The Darb Assabil service snapshot is missing");
        required(order.getShippingPaymentBy(), "The Darb Assabil payment policy snapshot is missing");
        required(order.getShippingCurrency(), "The shipping currency snapshot is missing");
        required(order.getCustomerName(), "Customer name is required");
        validatePhone(order.getCustomerPhone());
        validateCountry(order.getDestinationCountryCode());
        required(order.getDestinationCity(), "Destination city is required");
        required(order.getDestinationArea(), "Destination area is required");
        List<OrderItemEntity> physicalItems = physicalItems(order);
        if (physicalItems.isEmpty()) {
            throw invalid("This order does not contain physical products to ship");
        }
        for (OrderItemEntity item : physicalItems) {
            dimension(item.getWidthCM(), "width");
            dimension(item.getHeightCM(), "height");
            dimension(item.getLengthCM(), "length");
            if (item.getUnitPrice() == null || item.getUnitPrice().signum() < 0 || item.getQuantity() < 1) {
                throw invalid("One or more order products have invalid shipment values");
            }
        }
    }

    private Map<String, Object> contactPayload(OrderEntity order) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", truncate(required(order.getCustomerName(), "Customer name is required"), 100));
        payload.put("phone", validatePhone(order.getCustomerPhone()));
        return payload;
    }

    private Map<String, Object> shipmentPayload(OrderEntity order, String contactId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("service", required(order.getShippingServiceId(), "Shipping service is required"));
        String notes = shipmentNotes(order);
        if (notes != null) payload.put("notes", truncate(notes, 1000));
        payload.put("contacts", List.of(contactId));
        payload.put(
                "tags",
                List.of(truncate(required(order.getCustomerName(), "Customer name is required"), 100))
        );

        List<Map<String, Object>> products = new ArrayList<>();
        for (OrderItemEntity item : physicalItems(order)) {
            Map<String, Object> product = new LinkedHashMap<>();
            product.put("title", providerTitle(item));
            product.put("quantity", item.getQuantity());
            product.put("widthCM", dimension(item.getWidthCM(), "width"));
            product.put("heightCM", dimension(item.getHeightCM(), "height"));
            product.put("lengthCM", dimension(item.getLengthCM(), "length"));
            product.put("allowInspection", item.isAllowInspection());
            product.put("allowTesting", item.isAllowTesting());
            product.put("isFragile", item.isFragile());
            product.put("amount", item.getUnitPrice().setScale(2, RoundingMode.HALF_UP));
            product.put(
                    "currency",
                    toDarbCurrencyCode(
                            order.getShippingCurrency()
                    )
            );
            // Cash orders collect the product value plus delivery. Bank transfer
            // and Ezone Pay collect only delivery because products were paid separately.
            product.put("isChargeable", order.getPaymentMethod() == PaymentMethod.Cash);
            products.add(product);
        }
        payload.put("products", products);
        payload.put("allowSplitting", false);
        payload.put("paymentBy", "receiver");
        payload.put("to", destinationPayload(order));
        payload.put("isPickup", false);
        payload.put("allowCardPayment", false);

        /*
         * Darb documents metadata only as an optional object and does not
         * publish the accepted value schema. Numeric metadata values caused
         * the provider's generic "Invalid string has been provided" response.
         * The platform already stores the local order and merchant relation,
         * so no provider metadata is required for shipment creation.
         */
        return payload;
    }

    private List<OrderItemEntity> physicalItems(OrderEntity order) {
        if (order == null || order.getItems() == null) {
            return List.of();
        }
        return order.getItems().stream()
                .filter(item -> item.getProductType() != ProductType.Digital)
                .toList();
    }

    private String shipmentNotes(OrderEntity order) {
        String customerNotes = trim(order.getNotes());
        String paymentNote = switch (order.getPaymentMethod()) {
            case BankTransfer -> BANK_TRANSFER_NOTE;
            case EzonePay -> EZONE_PAY_NOTE;
            case Cash -> null;
        };

        if (paymentNote == null) return customerNotes;
        if (customerNotes == null) return paymentNote;
        return paymentNote + "\n\n" + customerNotes;
    }

    private Map<String, Object> destinationPayload(OrderEntity order) {
        Map<String, Object> to = new LinkedHashMap<>();
        to.put("countryCode", validateCountry(order.getDestinationCountryCode()).toLowerCase(Locale.ROOT));
        to.put("city", required(order.getDestinationCity(), "Destination city is required"));
        to.put("area", required(order.getDestinationArea(), "Destination area is required"));
        String address = trim(order.getDestinationAddress());
        if (address != null) to.put("address", truncate(address, 100));
        if (order.getDestinationLatitude() != null && order.getDestinationLongitude() != null) {
            to.put("location", Map.of(
                    "lat", order.getDestinationLatitude(),
                    "long", order.getDestinationLongitude()
            ));
        }
        return to;
    }

    private String providerTitle(OrderItemEntity item) {
        String title = trim(item.getProductName());
        String color = trim(item.getColorName());
        if (title != null && title.length() >= 3) {
            return truncate(color == null ? title : title + " - " + color, 100);
        }
        return "Item " + item.getProductId();
    }

    private BigDecimal dimension(BigDecimal value, String label) {
        if (value == null || value.signum() <= 0) {
            throw invalid("Product shipping " + label + " must be greater than zero");
        }
        return value.stripTrailingZeros();
    }

    private String validateCountry(String value) {
        String normalized = required(value, "Destination country is required").toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z]{3}")) throw invalid("Destination country must be an ISO-3 code");
        return normalized;
    }

    private String validatePhone(String value) {
        String normalized = required(
                value,
                "Customer phone is required for Darb Assabil"
        ).replaceAll("[\\s().-]", "");

        if (!normalized.matches("^\\+[1-9]\\d{7,14}$")) {
            throw invalid(
                    "Customer phone must use international format, for example +218912345678"
            );
        }

        return normalized;
    }

    /**
     * Darb accepts ISO currency codes in lowercase in shipment product
     * payloads. The platform keeps canonical uppercase values internally
     * and changes casing only at the provider boundary.
     */
    private String toDarbCurrencyCode(String value) {
        String normalized = required(
                value,
                "The shipping currency snapshot is missing"
        ).toUpperCase(Locale.ROOT);

        if (!normalized.matches("[A-Z]{3}")) {
            throw invalid(
                    "Shipping currency must be a three-letter ISO code"
            );
        }

        return normalized.toLowerCase(Locale.ROOT);
    }

    private String requiredText(JsonNode data, String field, String code, String message) {
        String value = optionalText(data, field);
        if (value == null) throw new DarbAssabilIntegrationException(HttpStatus.BAD_GATEWAY, code, message);
        return value;
    }

    private String optionalText(JsonNode data, String field) {
        if (data == null || data.isNull() || !data.isObject()) return null;
        JsonNode node = data.get(field);
        return node != null && node.isTextual() && !node.asText().isBlank() ? node.asText().trim() : null;
    }

    private String required(String value, String message) {
        String normalized = trim(value);
        if (normalized == null) throw invalid(message);
        return normalized;
    }

    private String trim(String value) {
        if (value == null) return null;
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private boolean blank(String value) {
        return trim(value) == null;
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.substring(0, Math.min(value.length(), max));
    }

    private DarbAssabilIntegrationException invalid(String message) {
        return new DarbAssabilIntegrationException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "DARB_ASSABIL_SHIPMENT_NOT_READY",
                message
        );
    }
}
