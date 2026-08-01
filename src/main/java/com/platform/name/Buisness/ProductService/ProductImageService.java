package com.platform.name.Buisness.ProductService;

import com.platform.name.Config.R2.R2Properties;
import com.platform.name.Domain.Product.Product;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductImageService {

    private static final int MAX_IMAGES = 10;
    private static final long MAX_FILE_SIZE = 8L * 1024L * 1024L;
    private static final Duration UPLOAD_URL_DURATION = Duration.ofMinutes(5);
    private static final Map<String, String> CONTENT_TYPE_EXTENSIONS = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp", "image/avif", "avif");
    private final S3Client r2S3Client;
    private final S3Presigner r2S3Presigner;
    private final R2Properties r2Properties;
    private final ProductService productService;
    private final ProductRepository productRepository;


    @Transactional(readOnly = true)
    public PresignedProductImageUpload createUploadUrl(Long merchantId, Long productId, String authProviderId, String contentType, Long fileSize) {

        Product product = productService.getProduct(merchantId, productId, authProviderId);

        int existingImageCount = product.getImages() == null ? 0 : product.getImages().size();

        if (existingImageCount >= MAX_IMAGES) {
            throw new IllegalArgumentException("A product can have at most 10 images");
        }

        String normalizedContentType = normalizeContentType(contentType);

        validateRequestedFileSize(fileSize);

        String extension = CONTENT_TYPE_EXTENSIONS.get(normalizedContentType);

        String objectKey = buildObjectKey(merchantId, productId, extension);

        PutObjectRequest putObjectRequest = PutObjectRequest.builder().bucket(r2Properties.bucketName()).key(objectKey).contentType(normalizedContentType).build();

        Instant expiresAt = Instant.now().plus(UPLOAD_URL_DURATION);

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder().signatureDuration(UPLOAD_URL_DURATION)
                        .putObjectRequest(putObjectRequest)
                        .build();

        PresignedPutObjectRequest signedRequest =
                r2S3Presigner.presignPutObject(presignRequest);

        return new PresignedProductImageUpload(signedRequest.url().toString(), objectKey, r2Properties.publicObjectUrl(objectKey),
                normalizedContentType,
                expiresAt
        );
    }


    @Transactional
    public ConfirmedProductImage confirmUpload(Long merchantId, Long productId, String authProviderId, String objectKey) {
        productService.getProduct(merchantId, productId, authProviderId);

        String normalizedObjectKey = validateAndNormalizeObjectKey(merchantId, productId, objectKey);

        ProductEntity product = productRepository.findByIdAndMerchantId(productId, merchantId)
                        .orElseThrow(() -> new IllegalArgumentException("Product not found"));

        List<String> currentImages = product.getImages() == null ? new ArrayList<>() : new ArrayList<>(product.getImages());

        if (currentImages.size() >= MAX_IMAGES) {
            throw new IllegalArgumentException("A product can have at most 10 images");
        }

        HeadObjectResponse uploadedObject = loadUploadedObject(normalizedObjectKey);
        String uploadedContentType = normalizeContentType(uploadedObject.contentType());

        Long uploadedSize = uploadedObject.contentLength();

        if (uploadedSize == null || uploadedSize <= 0) {
            throw new IllegalArgumentException("The uploaded image is empty");
        }

        if (uploadedSize > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("The uploaded image cannot exceed 8 MB");
        }

        String publicUrl = r2Properties.publicObjectUrl(normalizedObjectKey);

        if (!currentImages.contains(publicUrl)) {
            currentImages.add(publicUrl);
            product.setImages(currentImages);

            productRepository.save(product);
        }

        return new ConfirmedProductImage(normalizedObjectKey, publicUrl, List.copyOf(currentImages), uploadedContentType, uploadedSize);
    }

    private HeadObjectResponse loadUploadedObject(String objectKey) {
        try {HeadObjectRequest request = HeadObjectRequest.builder()
                            .bucket(r2Properties.bucketName())
                            .key(objectKey)
                            .build();

            return r2S3Client.headObject(request);
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                throw new IllegalArgumentException("The uploaded image was not found");
            }

            throw new IllegalStateException("Could not verify the uploaded image", exception);
        }
    }

    private String validateAndNormalizeObjectKey(Long merchantId, Long productId, String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException("Image object key is required");
        }

        String normalized = objectKey.trim();
        String expectedPrefix = "merchants/" + merchantId + "/products/" + productId + "/";

        if (!normalized.startsWith(expectedPrefix)) {
            throw new IllegalArgumentException("The image does not belong to this product");
        }

        if (normalized.contains("..") || normalized.contains("\\")) {
            throw new IllegalArgumentException("Invalid image object key");
        }

        return normalized;
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException("Image content type is required");
        }

        String normalized = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);

        if (!CONTENT_TYPE_EXTENSIONS.containsKey(normalized)) {
            throw new IllegalArgumentException("Only JPG, PNG, WebP and AVIF images are supported");
        }

        return normalized;
    }

    private void validateRequestedFileSize(Long fileSize) {
        if (fileSize == null || fileSize <= 0) {
            throw new IllegalArgumentException("Image file size is required");
        }

        if (fileSize > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("The image cannot exceed 8 MB");
        }
    }

    private String buildObjectKey(Long merchantId, Long productId, String extension) {
        return "merchants/" + merchantId + "/products/" + productId + "/" + UUID.randomUUID() + "." + extension;
    }

    public record PresignedProductImageUpload(String uploadUrl, String objectKey, String publicUrl, String contentType, Instant expiresAt) { }

    public record ConfirmedProductImage(String objectKey, String publicUrl, List<String> images, String contentType, Long fileSize) { }
}