package com.platform.name.Controller;

import com.platform.name.Buisness.Order.OrderService;
import com.platform.name.Domain.Order.OrderPublicRR.PublicCreateOrderRequest;
import com.platform.name.Domain.Order.OrderPublicRR.PublicOrderResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/storefronts")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class PublicOrderController {

    private final OrderService orderService;

    @PostMapping("/{merchantSlug}/orders")
    public ResponseEntity<PublicOrderResponse> createOrder(@PathVariable String merchantSlug, @RequestBody PublicCreateOrderRequest request) {
        PublicOrderResponse order = orderService.createOrder(merchantSlug, request);

        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }
}