package com.platform.name.Buisness.Store;

import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.Store.InvalidStorefrontRequestException;
import com.platform.name.Buisness.Exceptions.Store.StorefrontNotFoundException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Buisness.ProductService.ProductImageDimensionsReader;
import com.platform.name.Config.R2.R2Properties;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Domain.Merchant.MerchantRole;
import com.platform.name.Domain.Store.StorefrontSetupStatus;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.Store.StorefrontEntity;
import com.platform.name.Persistence.Entity.Store.StorefrontRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StorefrontAssetService {

    private static final long MAX_FILE_SIZE = 8L * 1024L * 1024L;
    private static final int MAX_EDGE = 6_000;
    private static final long MAX_PIXELS = 24_000_000L;

    private static final Map<String, String> CONTENT_TYPE_EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/avif", "avif"
    );

    private final S3Client r2S3Client;
    private final R2Properties r2Properties;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final StorefrontRepository storefrontRepository;

    public UploadedStorefrontImage uploadImage(
            Long merchantId,
            String authProviderId,
            MultipartFile file
    ) {
        validateMerchantAccess(merchantId, authProviderId);
        requireReadyStorefront(merchantId);

        if (file == null || file.isEmpty()) {
            throw new InvalidStorefrontRequestException("Choose an image to upload");
        }

        if (file.getSize() <= 0 || file.getSize() > MAX_FILE_SIZE) {
            throw new InvalidStorefrontRequestException("The image cannot exceed 8 MB");
        }

        String contentType = normalizeContentType(file.getContentType());
        byte[] bytes;

        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new InvalidStorefrontRequestException("The image could not be read");
        }

        if (bytes.length <= 0 || bytes.length > MAX_FILE_SIZE) {
            throw new InvalidStorefrontRequestException("The image cannot exceed 8 MB");
        }

        ProductImageDimensionsReader.Dimensions dimensions;

        try {
            dimensions = ProductImageDimensionsReader.read(bytes, contentType);
        } catch (IllegalArgumentException exception) {
            throw new InvalidStorefrontRequestException(exception.getMessage());
        }

        validateDimensions(dimensions);

        String objectKey = buildObjectKey(
                merchantId,
                CONTENT_TYPE_EXTENSIONS.get(contentType)
        );

        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(r2Properties.bucketName())
                .key(objectKey)
                .contentType(contentType)
                .contentLength((long) bytes.length)
                .contentDisposition("inline")
                .cacheControl("public, max-age=31536000, immutable")
                .metadata(Map.of(
                        "merchant-id", merchantId.toString(),
                        "asset-kind", "storefront",
                        "width", Integer.toString(dimensions.width()),
                        "height", Integer.toString(dimensions.height())
                ))
                .build();

        try {
            r2S3Client.putObject(
                    request,
                    RequestBody.fromBytes(bytes)
            );
        } catch (S3Exception exception) {
            throw new IllegalStateException(
                    "Could not store the storefront image",
                    exception
            );
        }

        return new UploadedStorefrontImage(
                r2Properties.publicObjectUrl(objectKey),
                dimensions.width(),
                dimensions.height(),
                contentType,
                (long) bytes.length
        );
    }

    private void requireReadyStorefront(Long merchantId) {
        StorefrontEntity storefront =
                storefrontRepository
                        .findByMerchantId(merchantId)
                        .orElseThrow(() ->
                                new StorefrontNotFoundException(
                                        "Storefront not found for merchant " +
                                                merchantId
                                )
                        );

        if (
                storefront.getSetupStatus() !=
                        StorefrontSetupStatus.Ready
        ) {
            throw new InvalidStorefrontRequestException(
                    "Complete storefront setup before uploading images"
            );
        }
    }

    private void validateDimensions(
            ProductImageDimensionsReader.Dimensions dimensions
    ) {
        long pixels =
                (long) dimensions.width() *
                        (long) dimensions.height();

        if (
                dimensions.width() > MAX_EDGE ||
                        dimensions.height() > MAX_EDGE ||
                        pixels > MAX_PIXELS
        ) {
            throw new InvalidStorefrontRequestException(
                    "The image cannot exceed 6000 pixels per side or 24 megapixels"
            );
        }
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            throw new InvalidStorefrontRequestException(
                    "The image content type is missing"
            );
        }

        String normalized = contentType
                .split(";")[0]
                .trim()
                .toLowerCase(Locale.ROOT);

        if ("image/jpg".equals(normalized)) {
            normalized = "image/jpeg";
        }

        if (!CONTENT_TYPE_EXTENSIONS.containsKey(normalized)) {
            throw new InvalidStorefrontRequestException(
                    "Use a JPG, PNG, WebP or AVIF image"
            );
        }

        return normalized;
    }

    private String buildObjectKey(
            Long merchantId,
            String extension
    ) {
        return "merchants/" +
                merchantId +
                "/storefront/assets/" +
                UUID.randomUUID() +
                "." +
                extension;
    }

    private void validateMerchantAccess(
            Long merchantId,
            String authProviderId
    ) {
        UserEntity user = userRepository
                .findByAuthProviderId(authProviderId)
                .orElseThrow(() ->
                        new UserNotFoundException("User not found")
                );

        var membership = membershipRepository.findByUserIdAndMerchantIdAndStatus(
                user.getId(), merchantId, MembershipStatus.Active
        ).orElse(null);

        if (membership == null) {
            throw new MerchantAccessDeniedException(
                    "You do not have access to this merchant"
            );
        }
        if (membership.getRole() == MerchantRole.Employee) {
            throw new MerchantAccessDeniedException("You are not allowed to manage storefront assets");
        }
    }

    public record UploadedStorefrontImage(
            String url,
            Integer width,
            Integer height,
            String contentType,
            Long fileSize
    ) {
    }
}
