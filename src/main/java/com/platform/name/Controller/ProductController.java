package com.platform.name.Controller;


import com.platform.name.Buisness.ProductService.ProductService;
import com.platform.name.Domain.Product.Product;
import com.platform.name.Domain.Product.ProductCategory;
import com.platform.name.Domain.Product.ProductRR.CreateProductRequest;
import com.platform.name.Domain.Product.ProductRR.PaginationResponse;
import com.platform.name.Domain.Product.ProductRR.ProductCountResponse;
import com.platform.name.Domain.Product.ProductRR.UpdateProductRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/products")
@RequiredArgsConstructor
public class ProductController {
    private final ProductService productService;

    @GetMapping
    public ResponseEntity<PaginationResponse<Product>> getAllProducts(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        PaginationResponse<Product> response = productService.getAllProducts(merchantId, jwt.getSubject(), page, size);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/categories")
    public ResponseEntity<java.util.List<ProductCategory>> getCategories(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(productService.getCategories(merchantId, jwt.getSubject()));
    }

    @GetMapping("/{productId}")
    public ResponseEntity<Product> getProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long productId) {
        Product product = productService.getProduct(merchantId, productId, jwt.getSubject());

        return ResponseEntity.ok(product);
    }

    @PostMapping
    public ResponseEntity<Product> createProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestBody CreateProductRequest request) {
        Product product = productService.createProduct(merchantId, request, jwt.getSubject());

        return ResponseEntity.status(HttpStatus.CREATED).body(product);
    }

    @PatchMapping("/{productId}")
    public ResponseEntity<Product> updateProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long productId, @RequestBody UpdateProductRequest request) {
        Product product = productService.updateProduct(merchantId, productId, request, jwt.getSubject());

        return ResponseEntity.ok(product);
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> deleteProduct(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long productId) {
        productService.deleteProduct(merchantId, productId, jwt.getSubject());

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/count")
    public ResponseEntity<ProductCountResponse> getProductCount(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        long count = productService.getProductCount(merchantId, jwt.getSubject());

        return ResponseEntity.ok(new ProductCountResponse(count));
    }
}
