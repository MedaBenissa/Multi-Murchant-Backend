package com.platform.name.Controller;

import com.platform.name.Buisness.ProductService.ProductImageService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/products/{productId}/images")
@RequiredArgsConstructor
public class ProductImageController {

    private final ProductImageService productImageService;

    @PostMapping("/upload-url")
    public ResponseEntity<UploadUrlResponse> createUploadUrl(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long productId,
            @RequestBody UploadUrlRequest request
    ) {
        ProductImageService.PresignedProductImageUpload result = productImageService.createUploadUrl(
                merchantId,
                productId,
                jwt.getSubject(),
                request.contentType(),
                request.fileSize(),
                request.width(),
                request.height()
        );

        return ResponseEntity.ok(new UploadUrlResponse(
                result.uploadUrl(),
                result.objectKey(),
                result.publicUrl(),
                result.contentType(),
                result.expiresAt(),
                result.width(),
                result.height()
        ));
    }

    @PostMapping("/confirm")
    public ResponseEntity<ConfirmUploadResponse> confirmUpload(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long productId,
            @RequestBody ConfirmUploadRequest request
    ) {
        ProductImageService.ConfirmedProductImage result = productImageService.confirmUpload(
                merchantId,
                productId,
                jwt.getSubject(),
                request.objectKey()
        );

        return ResponseEntity.ok(new ConfirmUploadResponse(
                result.objectKey(),
                result.publicUrl(),
                result.images(),
                result.contentType(),
                result.fileSize(),
                result.width(),
                result.height()
        ));
    }

    @DeleteMapping
    public ResponseEntity<DeleteImageResponse> deleteImage(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long productId,
            @RequestParam String imageUrl
    ) {
        List<String> images = productImageService.deleteImage(
                merchantId,
                productId,
                jwt.getSubject(),
                imageUrl
        );

        return ResponseEntity.ok(new DeleteImageResponse(images));
    }

    public record UploadUrlRequest(
            String contentType,
            Long fileSize,
            Integer width,
            Integer height
    ) {
    }

    public record UploadUrlResponse(
            String uploadUrl,
            String objectKey,
            String publicUrl,
            String contentType,
            Instant expiresAt,
            Integer width,
            Integer height
    ) {
    }

    public record ConfirmUploadRequest(String objectKey) {
    }

    public record ConfirmUploadResponse(
            String objectKey,
            String publicUrl,
            List<String> images,
            String contentType,
            Long fileSize,
            Integer width,
            Integer height
    ) {
    }

    public record DeleteImageResponse(List<String> images) {
    }
}
