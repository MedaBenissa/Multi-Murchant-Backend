package com.platform.name.Controller;


import com.platform.name.Buisness.Order.OrderService;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentService;
import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderPublicRR.PublicCreateOrderRequest;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderResponse;
import com.platform.name.Domain.Order.OrderRR.CreateOrderRequest;
import com.platform.name.Domain.Order.OrderRR.UpdateOrderStatusRequest;
import com.platform.name.Domain.Order.OrderRR.UpdatePaymentStatusRequest;
import com.platform.name.Domain.Product.ProductRR.PaginationResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/orders")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class OrderController {
    private final OrderService orderService;
    private final DarbAssabilShipmentService darbAssabilShipmentService;

    @GetMapping
    public ResponseEntity<PaginationResponse<Order>> getOrders(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        Page<Order> orders = orderService.getOrders(merchantId, jwt.getSubject(), page, size);

        PaginationResponse<Order> response = PaginationResponse.<Order>builder()
                        .content(orders.getContent())
                        .page(orders.getNumber())
                        .size(orders.getSize())
                        .totalElements(orders.getTotalElements())
                        .totalPages(orders.getTotalPages())
                        .first(orders.isFirst())
                        .last(orders.isLast())
                        .hasNext(orders.hasNext())
                        .hasPrevious(orders.hasPrevious())
                        .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<Order> getOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long orderId) {
        Order order = orderService.getOrder(merchantId, orderId, jwt.getSubject());

        return ResponseEntity.ok(order);
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<Order> cancelOrder(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        darbAssabilShipmentService
                .cancelRemoteForOrderIfPresent(
                        merchantId,
                        orderId,
                        jwt.getSubject()
                );

        return ResponseEntity.ok(
                orderService.cancelOrder(
                        merchantId,
                        orderId,
                        jwt.getSubject()
                )
        );
    }

    @PatchMapping("/{orderId}/status")
    public ResponseEntity<Order> updateOrderStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long orderId, @RequestBody UpdateOrderStatusRequest request) {
        Order updatedOrder = orderService.updateOrderStatus(merchantId, orderId, jwt.getSubject(), request.orderStatus());

        return ResponseEntity.ok(
                updatedOrder
        );
    }

    @PatchMapping("/{orderId}/payment-status")
    public ResponseEntity<Order> updatePaymentStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long orderId, @RequestBody UpdatePaymentStatusRequest request) {
        Order updatedOrder = orderService.updatePaymentStatus(merchantId, orderId, jwt.getSubject(), request.paymentStatus());

        return ResponseEntity.ok(updatedOrder);
    }
}
