package com.platform.name.Buisness.ProductService;

import com.platform.name.Config.R2.R2Properties;
import com.platform.name.Domain.Product.Product;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Persistence.Entity.Product.ProductEntity;
import com.platform.name.Persistence.Entity.Product.ProductRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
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

    private static final int MAX_PHYSICAL_IMAGES = 10;
    private static final int MAX_DIGITAL_IMAGES = 2;
    private static final long MAX_FILE_SIZE = 2L * 1024L * 1024L;
    private static final int REQUIRED_WIDTH = 1200;
    private static final int REQUIRED_HEIGHT = 1200;
    private static final Duration UPLOAD_URL_DURATION = Duration.ofMinutes(5);
    private static final Map<String, String> CONTENT_TYPE_EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/avif", "avif"
    );

    private final S3Client r2S3Client;
    private final S3Presigner r2S3Presigner;
    private final R2Properties r2Properties;
    private final ProductService productService;
    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public PresignedProductImageUpload createUploadUrl(
            Long merchantId,
            Long productId,
            String authProviderId,
            String contentType,
            Long fileSize,
            Integer width,
            Integer height
    ) {
        ProductEntity product = productService.requireManagedProductEntity(merchantId, productId, authProviderId);
        int existingImageCount = product.getImages() == null ? 0 : product.getImages().size();
        int maximumImages = maximumImages(product.getProductType());

        if (existingImageCount >= maximumImages) {
            throw new IllegalArgumentException("This product can have at most " + maximumImages + " images");
        }

        String normalizedContentType = normalizeContentType(contentType);
        validateRequestedFileSize(fileSize);
        validateRequiredDimensions(width, height);

        String extension = CONTENT_TYPE_EXTENSIONS.get(normalizedContentType);
        String objectKey = buildObjectKey(merchantId, productId, extension);

        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(r2Properties.bucketName())
                .key(objectKey)
                .contentType(normalizedContentType)
                .build();

        Instant expiresAt = Instant.now().plus(UPLOAD_URL_DURATION);

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(UPLOAD_URL_DURATION)
                .putObjectRequest(putObjectRequest)
                .build();

        PresignedPutObjectRequest signedRequest = r2S3Presigner.presignPutObject(presignRequest);

        return new PresignedProductImageUpload(
                signedRequest.url().toString(),
                objectKey,
                r2Properties.publicObjectUrl(objectKey),
                normalizedContentType,
                expiresAt,
                REQUIRED_WIDTH,
                REQUIRED_HEIGHT
        );
    }

    @Transactional
    public ConfirmedProductImage confirmUpload(
            Long merchantId,
            Long productId,
            String authProviderId,
            String objectKey
    ) {
        productService.requireManagedProductEntity(merchantId, productId, authProviderId);

        String normalizedObjectKey = validateAndNormalizeObjectKey(merchantId, productId, objectKey);

        ProductEntity product = productRepository.findByIdAndMerchantId(productId, merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Product not found"));

        List<String> currentImages = product.getImages() == null
                ? new ArrayList<>()
                : new ArrayList<>(product.getImages());

        int maximumImages = maximumImages(product.getProductType());
        if (currentImages.size() >= maximumImages) {
            deleteUploadedObject(normalizedObjectKey);
            throw new IllegalArgumentException("This product can have at most " + maximumImages + " images");
        }

        HeadObjectResponse uploadedObject = loadUploadedObject(normalizedObjectKey);

        String uploadedContentType;
        Long uploadedSize;
        ProductImageDimensionsReader.Dimensions dimensions;

        try {
            uploadedContentType = normalizeContentType(uploadedObject.contentType());
            uploadedSize = uploadedObject.contentLength();
            validateUploadedFileSize(uploadedSize);

            byte[] uploadedBytes = loadUploadedImageBytes(normalizedObjectKey);

            if (uploadedBytes.length != uploadedSize) {
                throw new IllegalArgumentException("The uploaded image size could not be verified");
            }

            dimensions = ProductImageDimensionsReader.read(uploadedBytes, uploadedContentType);
            validateRequiredDimensions(dimensions.width(), dimensions.height());
        } catch (IllegalArgumentException exception) {
            deleteUploadedObject(normalizedObjectKey);
            throw exception;
        }

        String publicUrl = r2Properties.publicObjectUrl(normalizedObjectKey);

        if (!currentImages.contains(publicUrl)) {
            currentImages.add(publicUrl);
            product.setImages(currentImages);
            productRepository.save(product);
        }

        return new ConfirmedProductImage(
                normalizedObjectKey,
                publicUrl,
                List.copyOf(currentImages),
                uploadedContentType,
                uploadedSize,
                dimensions.width(),
                dimensions.height()
        );
    }

    @Transactional
    public List<String> deleteImage(
            Long merchantId,
            Long productId,
            String authProviderId,
            String imageUrl
    ) {
        productService.requireManagedProductEntity(merchantId, productId, authProviderId);

        ProductEntity product = productRepository.findByIdAndMerchantId(productId, merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Product not found"));

        String normalizedImageUrl = requireImageUrl(imageUrl);
        String objectKey = objectKeyFromPublicUrl(merchantId, productId, normalizedImageUrl);

        List<String> currentImages = product.getImages() == null
                ? new ArrayList<>()
                : new ArrayList<>(product.getImages());

        if (!currentImages.contains(normalizedImageUrl)) {
            throw new IllegalArgumentException("The image does not belong to this product");
        }

        boolean usedByColor = product.getColors() != null && product.getColors().stream()
                .filter(color -> color.getImageUrls() != null)
                .anyMatch(color -> color.getImageUrls().contains(normalizedImageUrl));

        if (usedByColor) {
            throw new IllegalStateException("Remove this image from the color options before deleting it");
        }

        deleteStoredObject(objectKey);

        currentImages.remove(normalizedImageUrl);
        product.setImages(currentImages);
        productRepository.save(product);

        return List.copyOf(currentImages);
    }


    private int maximumImages(ProductType productType) {
        return productType == ProductType.Digital ? MAX_DIGITAL_IMAGES : MAX_PHYSICAL_IMAGES;
    }

    private HeadObjectResponse loadUploadedObject(String objectKey) {
        try {
            HeadObjectRequest request = HeadObjectRequest.builder()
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

    private byte[] loadUploadedImageBytes(String objectKey) {
        try {
            GetObjectRequest request = GetObjectRequest.builder()
                    .bucket(r2Properties.bucketName())
                    .key(objectKey)
                    .range("bytes=0-" + MAX_FILE_SIZE)
                    .build();

            return r2S3Client.getObjectAsBytes(request).asByteArray();
        } catch (S3Exception exception) {
            throw new IllegalStateException("Could not inspect the uploaded image", exception);
        }
    }

    private void deleteUploadedObject(String objectKey) {
        try {
            DeleteObjectRequest request = DeleteObjectRequest.builder()
                    .bucket(r2Properties.bucketName())
                    .key(objectKey)
                    .build();

            r2S3Client.deleteObject(request);
        } catch (S3Exception ignored) {
            // The invalid upload is rejected even if cleanup must be retried by storage lifecycle rules.
        }
    }

    private void deleteStoredObject(String objectKey) {
        try {
            DeleteObjectRequest request = DeleteObjectRequest.builder()
                    .bucket(r2Properties.bucketName())
                    .key(objectKey)
                    .build();

            r2S3Client.deleteObject(request);
        } catch (S3Exception exception) {
            throw new IllegalStateException("Could not delete the product image", exception);
        }
    }

    private String requireImageUrl(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) {
            throw new IllegalArgumentException("Image URL is required");
        }

        return imageUrl.trim();
    }

    private String objectKeyFromPublicUrl(Long merchantId, Long productId, String imageUrl) {
        String publicUrlPrefix = r2Properties.publicBaseUrl() + "/";

        if (!imageUrl.startsWith(publicUrlPrefix)) {
            throw new IllegalArgumentException("The image does not belong to this product");
        }

        return validateAndNormalizeObjectKey(
                merchantId,
                productId,
                imageUrl.substring(publicUrlPrefix.length())
        );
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
            throw new IllegalArgumentException("The optimized image cannot exceed 2 MB");
        }
    }

    private void validateUploadedFileSize(Long fileSize) {
        if (fileSize == null || fileSize <= 0) {
            throw new IllegalArgumentException("The uploaded image is empty");
        }

        if (fileSize > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("The uploaded image cannot exceed 2 MB");
        }
    }

    private void validateRequiredDimensions(Integer width, Integer height) {
        if (width == null || height == null) {
            throw new IllegalArgumentException("Image dimensions are required");
        }

        if (width != REQUIRED_WIDTH || height != REQUIRED_HEIGHT) {
            throw new IllegalArgumentException(
                    "Product images must be exactly " + REQUIRED_WIDTH + " x " + REQUIRED_HEIGHT + " pixels"
            );
        }
    }

    private String buildObjectKey(Long merchantId, Long productId, String extension) {
        return "merchants/" + merchantId + "/products/" + productId + "/" + UUID.randomUUID() + "." + extension;
    }

    public record PresignedProductImageUpload(
            String uploadUrl,
            String objectKey,
            String publicUrl,
            String contentType,
            Instant expiresAt,
            Integer width,
            Integer height
    ) {
    }

    public record ConfirmedProductImage(
            String objectKey,
            String publicUrl,
            List<String> images,
            String contentType,
            Long fileSize,
            Integer width,
            Integer height
    ) {
    }
}
