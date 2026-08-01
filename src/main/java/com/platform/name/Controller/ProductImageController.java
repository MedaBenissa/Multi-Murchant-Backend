package com.platform.name.Controller;

import com.platform.name.Buisness.ProductService.ProductImageService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping(
        "/api/v1/merchants/{merchantId}" +
                "/products/{productId}/images"
)
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class ProductImageController {

    private final ProductImageService productImageService;

    @PostMapping("/upload-url")
    public ResponseEntity<UploadUrlResponse> createUploadUrl(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long productId, @RequestBody UploadUrlRequest request) {
        ProductImageService.PresignedProductImageUpload result = productImageService
                .createUploadUrl(
                        merchantId,
                        productId,
                        jwt.getSubject(),
                        request.contentType(),
                        request.fileSize()
                );

        return ResponseEntity.ok(new UploadUrlResponse(
                        result.uploadUrl(),
                        result.objectKey(),
                        result.publicUrl(),
                        result.contentType(),
                        result.expiresAt()
                )
        );
    }

    @PostMapping("/confirm")
    public ResponseEntity<ConfirmUploadResponse> confirmUpload(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long productId, @RequestBody ConfirmUploadRequest request) {
        ProductImageService.ConfirmedProductImage result = productImageService.confirmUpload(
                merchantId,
                productId,
                jwt.getSubject(),
                request.objectKey());

        return ResponseEntity.ok(new ConfirmUploadResponse(
                        result.objectKey(),
                        result.publicUrl(),
                        result.images(),
                        result.contentType(),
                        result.fileSize()
                )
        );
    }

    public record UploadUrlRequest(String contentType, Long fileSize) { }

    public record UploadUrlResponse(String uploadUrl, String objectKey, String publicUrl, String contentType, Instant expiresAt) { }

    public record ConfirmUploadRequest(String objectKey) { }

    public record ConfirmUploadResponse(String objectKey, String publicUrl, List<String> images, String contentType, Long fileSize) { }
}
