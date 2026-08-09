package com.platform.name.Controller;


import com.platform.name.Buisness.Order.OrderService;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.*;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilCatalogService;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilConnectionService;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilSettingsService;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentService;
import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderShipment;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentStatus;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/integrations/darb-assabil")
@RequiredArgsConstructor
public class DarbAssabilIntegrationController {
    private final DarbAssabilConnectionService connectionService;
    private final DarbAssabilCatalogService catalogService;
    private final DarbAssabilSettingsService settingsService;
    private final DarbAssabilShipmentService shipmentService;
    private final OrderService orderService;

    @PostMapping("/connection")
    public ResponseEntity<DarbAssabilConnectionResponse> connect(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @Valid @RequestBody ConnectDarbAssabilRequest request
    ) {
        DarbAssabilConnectionResponse response = connectionService.connect(merchantId, jwt.getSubject(), request);
        catalogService.clearReferenceCache(merchantId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/connection")
    public ResponseEntity<DarbAssabilConnectionResponse> getConnection(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return ResponseEntity.ok(connectionService.getConnection(merchantId, jwt.getSubject()));
    }

    @PostMapping("/connection/verify")
    public ResponseEntity<DarbAssabilConnectionResponse> verify(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return ResponseEntity.ok(connectionService.verify(merchantId, jwt.getSubject()));
    }

    @DeleteMapping("/connection")
    public ResponseEntity<Void> disconnect(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        connectionService.disconnect(merchantId, jwt.getSubject());
        catalogService.clearReferenceCache(merchantId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/wallet/metadata")
    public ResponseEntity<DarbAssabilApiResponse> walletMetadata(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return ResponseEntity.ok(catalogService.walletMetadata(merchantId, jwt.getSubject()));
    }

    @GetMapping("/catalog/branches")
    public ResponseEntity<DarbAssabilApiResponse> branches(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestParam(required = false) String remoteId,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "100") int limit
    ) {
        return ResponseEntity.ok(catalogService.branches(
                merchantId,
                jwt.getSubject(),
                remoteId,
                search,
                offset,
                limit
        ));
    }

    @GetMapping("/catalog/reference-data")
    public ResponseEntity<DarbAssabilReferenceDataResponse> referenceData(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestParam(defaultValue = "false") boolean refresh
    ) {
        return ResponseEntity.ok(catalogService.referenceData(
                merchantId,
                jwt.getSubject(),
                refresh
        ));
    }

    @GetMapping("/catalog/service-rates")
    public ResponseEntity<DarbAssabilApiResponse> serviceRates(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestParam(required = false) String remoteId,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "100") int limit
    ) {
        return ResponseEntity.ok(catalogService.serviceRates(
                merchantId,
                jwt.getSubject(),
                remoteId,
                search,
                offset,
                limit
        ));
    }

    @PostMapping("/orders/{orderId}/shipment")
    public ResponseEntity<Order> createShipment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(shipmentService.createForOrder(
                merchantId,
                orderId,
                jwt.getSubject()
        ));
    }

    @PostMapping("/orders/{orderId}/shipment/sync")
    public ResponseEntity<Order> syncShipment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        Order synchronizedOrder =
                shipmentService.syncForOrder(
                        merchantId,
                        orderId,
                        jwt.getSubject()
                );

        /*
         * When Darb confirms that an unpaid shipment was deleted or
         * cancelled, keep the local commerce state consistent as well.
         *
         * Paid orders are excluded because they need the explicit refund
         * workflow instead of silently changing financial state during sync.
         */
        if (shouldAutoCancelLocalOrder(synchronizedOrder)) {
            synchronizedOrder =
                    orderService.cancelOrder(
                            merchantId,
                            orderId,
                            jwt.getSubject()
                    );
        } else if (shouldAutoCompleteLocalOrder(synchronizedOrder)) {
            synchronizedOrder =
                    orderService.updateOrderStatus(
                            merchantId,
                            orderId,
                            jwt.getSubject(),
                            OrderStatus.Completed
                    );
        }

        return ResponseEntity.ok(synchronizedOrder);
    }

    @DeleteMapping("/orders/{orderId}/shipment")
    public ResponseEntity<Order> cancelShipment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(
                shipmentService.cancelRemoteForOrderIfPresent(
                        merchantId,
                        orderId,
                        jwt.getSubject()
                )
        );
    }

    @GetMapping("/settings")
    public ResponseEntity<DarbAssabilSettingsResponse> getSettings(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return settingsService.find(merchantId, jwt.getSubject())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/settings")
    public ResponseEntity<DarbAssabilSettingsResponse> updateSettings(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @Valid @RequestBody UpdateDarbAssabilSettingsRequest request
    ) {
        return ResponseEntity.ok(settingsService.update(
                merchantId,
                jwt.getSubject(),
                request
        ));
    }

    private boolean shouldAutoCompleteLocalOrder(
            Order order
    ) {
        if (
                order == null ||
                order.getOrderStatus() != OrderStatus.Confirmed
        ) {
            return false;
        }

        OrderShipment shipment =
                order.getDarbAssabilShipment();

        return shipment != null &&
                shipment.getRemoteStatus() != null &&
                shipment.getRemoteStatus()
                        .trim()
                        .equalsIgnoreCase("completed");
    }

    private boolean shouldAutoCancelLocalOrder(
            Order order
    ) {
        if (
                order == null ||
                (
                        order.getOrderStatus() != OrderStatus.Pending &&
                        order.getOrderStatus() != OrderStatus.Confirmed
                ) ||
                order.getPaymentStatus() == PaymentStatus.Paid ||
                order.getPaymentStatus() == PaymentStatus.Refunded ||
                order.getPaymentStatus() == PaymentStatus.Cancelled
        ) {
            return false;
        }

        OrderShipment shipment =
                order.getDarbAssabilShipment();

        if (
                shipment == null ||
                shipment.getRemoteStatus() == null
        ) {
            return false;
        }

        String remoteStatus =
                shipment.getRemoteStatus()
                        .trim()
                        .toLowerCase();

        return remoteStatus.equals("deleted") ||
                remoteStatus.equals("cancelled") ||
                remoteStatus.equals("cancel-confirmed");
    }

}