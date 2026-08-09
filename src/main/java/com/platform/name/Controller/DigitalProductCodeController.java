package com.platform.name.Controller;

import com.platform.name.Buisness.ProductService.Digital.DigitalProductInventoryService;
import com.platform.name.Buisness.ProductService.ProductService;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/products/{productId}/digital-codes")
@RequiredArgsConstructor
public class DigitalProductCodeController {
    private final ProductService productService;
    private final DigitalProductInventoryService inventoryService;

    @GetMapping
    public ResponseEntity<DigitalCodesResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long productId
    ) {
        ProductEntity product = productService.requireManagedProductEntity(merchantId, productId, jwt.getSubject());
        return ResponseEntity.ok(new DigitalCodesResponse(
                inventoryService.summary(productId),
                inventoryService.listCodes(product)
        ));
    }

    @PostMapping
    public ResponseEntity<DigitalCodesResponse> add(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long productId,
            @RequestBody AddDigitalCodesRequest request
    ) {
        ProductEntity product = productService.requireManagedProductEntity(merchantId, productId, jwt.getSubject());
        inventoryService.addCodes(product, request == null ? null : request.codes());
        return ResponseEntity.status(HttpStatus.CREATED).body(new DigitalCodesResponse(
                inventoryService.summary(productId),
                inventoryService.listCodes(product)
        ));
    }

    @DeleteMapping("/{codeId}")
    public ResponseEntity<Void> revoke(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long productId,
            @PathVariable Long codeId
    ) {
        ProductEntity product = productService.requireManagedProductEntity(merchantId, productId, jwt.getSubject());
        inventoryService.revokeAvailableCode(product, codeId);
        return ResponseEntity.noContent().build();
    }

    public record AddDigitalCodesRequest(List<String> codes) {}

    public record DigitalCodesResponse(
            DigitalProductInventoryService.InventorySummary inventory,
            List<DigitalProductInventoryService.CodeSummary> codes
    ) {}
}
