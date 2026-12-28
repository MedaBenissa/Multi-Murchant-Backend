package com.platform.name.Controller;


import com.platform.name.Buisness.Order.OrderService;
import com.platform.name.Buisness.Payment.OrderPaymentService;
import com.platform.name.Integration.ErpNext.DarbAssabil.DarbAssabilShipmentService;
import com.platform.name.Domain.Order.Order;
import com.platform.name.Domain.Order.OrderRR.UpdateOrderStatusRequest;
import com.platform.name.Domain.Order.OrderRR.UpdatePaymentStatusRequest;
import com.platform.name.Domain.Product.ProductRR.PaginationResponse;
import com.platform.name.Integration.ErpNext.EzonePay.EzonePayPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/orders")
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;
    private final DarbAssabilShipmentService darbAssabilShipmentService;
    private final OrderPaymentService orderPaymentService;
    private final EzonePayPaymentService ezonePayPaymentService;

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

    public record Refund(java.math.BigDecimal amount) {}

    @PostMapping("/{orderId}/refunds")
    public ResponseEntity<java.util.Map<String,String>> refund(@AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId, @PathVariable Long orderId,
            @RequestHeader("Idempotency-Key") String key, @RequestBody Refund body) {
        orderService.requestRefund(merchantId,orderId,jwt.getSubject(),key,body.amount());
        return ResponseEntity.accepted().body(java.util.Map.of("operationId",key,"status","ACCEPTED"));
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<Order> cancelOrder(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        orderService.authorizeCancellation(merchantId, orderId, jwt.getSubject());
        ezonePayPaymentService.cancelRemotePaymentLinkForOrder(merchantId, orderId);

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

    @GetMapping("/{orderId}/payment-proof")
    public ResponseEntity<byte[]> getPaymentProof(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        OrderPaymentService.PaymentProofFile proof = orderPaymentService.getPaymentProof(
                merchantId, orderId, jwt.getSubject()
        );
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(proof.contentType()));
        headers.setContentLength(proof.fileSize());
        headers.setContentDisposition(ContentDisposition.inline().filename(proof.fileName()).build());
        headers.setCacheControl(CacheControl.noStore().getHeaderValue());
        headers.set("X-Content-Type-Options", "nosniff");
        return new ResponseEntity<>(proof.bytes(), headers, HttpStatus.OK);
    }

    @PostMapping("/{orderId}/payment/approve")
    public ResponseEntity<Order> approveBankTransfer(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(orderPaymentService.approveBankTransfer(
                merchantId, orderId, jwt.getSubject()
        ));
    }

    @PostMapping("/{orderId}/payment/reject")
    public ResponseEntity<Order> rejectBankTransfer(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(orderPaymentService.rejectBankTransfer(
                merchantId, orderId, jwt.getSubject()
        ));
    }

    @PatchMapping("/{orderId}/payment-status")
    public ResponseEntity<Order> updatePaymentStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long orderId, @RequestBody UpdatePaymentStatusRequest request) {
        Order updatedOrder = orderService.updatePaymentStatus(merchantId, orderId, jwt.getSubject(), request.paymentStatus());

        return ResponseEntity.ok(updatedOrder);
    }
}
