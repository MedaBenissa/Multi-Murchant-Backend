package com.platform.name.Buisness.Payment;

import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Payment.OrderPaymentProofEntity;
import com.platform.name.Persistence.Entity.Payment.OrderPaymentProofRepository;
import com.platform.name.Config.R2.R2Properties;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentProofService {
    private static final Logger log = LoggerFactory.getLogger(PaymentProofService.class);
    private static final long MAX_FILE_SIZE = 5L * 1024L * 1024L;
    private static final long MAX_PIXEL_COUNT = 40_000_000L;
    private static final int MAX_DIMENSION = 12_000;
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png"
    );

    private final OrderPaymentProofRepository proofRepository;
    private final S3Client r2S3Client;
    private final R2Properties r2Properties;

    public ValidatedPaymentProof validateUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Payment proof image is required");
        }

        long requestedSize = file.getSize();
        if (requestedSize <= 0 || requestedSize > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("Payment proof image cannot exceed 5 MB");
        }

        String contentType = normalizeContentType(file.getContentType());
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw new IllegalArgumentException("Payment proof image could not be read", exception);
        }

        if (bytes.length == 0 || bytes.length != requestedSize || bytes.length > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("Payment proof image size could not be verified");
        }

        Dimensions dimensions = switch (contentType) {
            case "image/png" -> pngDimensions(bytes);
            case "image/jpeg" -> jpegDimensions(bytes);
            default -> throw new IllegalArgumentException("Only JPG and PNG payment proof images are supported");
        };
        validateDimensions(dimensions);

        String originalName = sanitizeFileName(file.getOriginalFilename(), EXTENSIONS.get(contentType));

        return new ValidatedPaymentProof(
                originalName,
                contentType,
                (long) bytes.length,
                sha256(bytes),
                bytes,
                dimensions.width(),
                dimensions.height()
        );
    }

    public OrderPaymentProofEntity saveProof(
            OrderEntity order,
            ValidatedPaymentProof proof
    ) {
        if (order == null || order.getId() == null || order.getMerchantId() == null) {
            throw new IllegalArgumentException("A saved order is required before storing payment proof");
        }
        if (proof == null) {
            throw new IllegalArgumentException("Payment proof is required");
        }
        if (proofRepository.existsByOrderIdAndMerchantId(order.getId(), order.getMerchantId())) {
            throw new IllegalStateException("Payment proof already exists for this order");
        }

        String objectKey = buildObjectKey(order, proof);
        uploadPrivateObject(objectKey, proof);
        try {
            return proofRepository.save(
                    OrderPaymentProofEntity.builder()
                        .merchantId(order.getMerchantId())
                        .orderId(order.getId())
                        .originalFileName(proof.originalFileName())
                        .contentType(proof.contentType())
                        .fileSize(proof.fileSize())
                        .sha256(proof.sha256())
                        .objectKey(objectKey)
                        .uploadedAt(Instant.now())
                        .build()
            );
        } catch (RuntimeException exception) {
            deletePrivateObject(objectKey);
            throw exception;
        }
    }

    public byte[] loadProofBytes(OrderPaymentProofEntity proof) {
        if (proof == null) throw new IllegalArgumentException("Payment proof is required");
        if (proof.getObjectKey() == null || proof.getObjectKey().isBlank()) {
            if (proof.getImageData() == null) throw new IllegalStateException("Payment proof data is unavailable");
            return proof.getImageData();
        }
        try {
            byte[] bytes = r2S3Client.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(r2Properties.requirePrivateBucketName())
                    .key(proof.getObjectKey()).build()).asByteArray();
            if (bytes.length != proof.getFileSize() || !sha256(bytes).equals(proof.getSha256())) {
                throw new IllegalStateException("Payment proof integrity verification failed");
            }
            return bytes;
        } catch (SdkException exception) {
            throw storageUnavailable(exception);
        }
    }

    private String buildObjectKey(OrderEntity order, ValidatedPaymentProof proof) {
        return "private/payment-proofs/merchant-" + order.getMerchantId()
                + "/order-" + order.getId() + "/" + UUID.randomUUID()
                + "." + EXTENSIONS.get(proof.contentType());
    }

    private void uploadPrivateObject(String objectKey, ValidatedPaymentProof proof) {
        try {
            r2S3Client.putObject(PutObjectRequest.builder()
                            .bucket(r2Properties.requirePrivateBucketName())
                            .key(objectKey)
                            .contentType(proof.contentType())
                            .contentDisposition("inline; filename=\"" + proof.originalFileName().replace("\"", "") + "\"")
                            .cacheControl("no-store")
                            .metadata(Map.of("sha256", proof.sha256()))
                            .build(), RequestBody.fromBytes(proof.bytes()));
        } catch (SdkException exception) {
            throw storageUnavailable(exception);
        }
    }

    private void deletePrivateObject(String objectKey) {
        try {
            r2S3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(r2Properties.requirePrivateBucketName()).key(objectKey).build());
        } catch (RuntimeException ignored) {
            // Storage lifecycle rules can collect an orphan if cleanup must be retried.
        }
    }

    private ResponseStatusException storageUnavailable(SdkException exception) {
        log.warn("Payment proof R2 upload failed: {}", exception.getClass().getSimpleName());
        // Keep provider details out of the public API response.
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Payment proof storage is temporarily unavailable",
                exception
        );
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException("Payment proof image type is required");
        }

        String normalized = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (!EXTENSIONS.containsKey(normalized)) {
            throw new IllegalArgumentException("Only JPG and PNG payment proof images are supported");
        }
        return normalized;
    }

    private String sanitizeFileName(String value, String extension) {
        String fileName = value == null ? "payment-proof." + extension : value.trim();
        fileName = fileName.replace('\\', '/');
        int slash = fileName.lastIndexOf('/');
        if (slash >= 0) {
            fileName = fileName.substring(slash + 1);
        }
        fileName = fileName.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (fileName.isBlank()) {
            fileName = "payment-proof." + extension;
        }
        if (fileName.length() > 255) {
            fileName = fileName.substring(fileName.length() - 255);
        }
        return fileName;
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private Dimensions pngDimensions(byte[] bytes) {
        byte[] signature = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        if (bytes.length < 24) {
            throw invalidImage();
        }
        for (int index = 0; index < signature.length; index++) {
            if (bytes[index] != signature[index]) {
                throw invalidImage();
            }
        }
        if (readIntBigEndian(bytes, 8) != 13
                || bytes[12] != 'I'
                || bytes[13] != 'H'
                || bytes[14] != 'D'
                || bytes[15] != 'R') {
            throw invalidImage();
        }
        int width = readIntBigEndian(bytes, 16);
        int height = readIntBigEndian(bytes, 20);
        return new Dimensions(width, height);
    }

    private Dimensions jpegDimensions(byte[] bytes) {
        if (bytes.length < 4 || unsigned(bytes[0]) != 0xFF || unsigned(bytes[1]) != 0xD8) {
            throw invalidImage();
        }

        int offset = 2;
        while (offset + 3 < bytes.length) {
            while (offset < bytes.length && unsigned(bytes[offset]) != 0xFF) {
                offset++;
            }
            while (offset < bytes.length && unsigned(bytes[offset]) == 0xFF) {
                offset++;
            }
            if (offset >= bytes.length) {
                break;
            }

            int marker = unsigned(bytes[offset++]);
            if (marker == 0xD9 || marker == 0xDA) {
                break;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                continue;
            }
            if (offset + 1 >= bytes.length) {
                throw invalidImage();
            }

            int length = (unsigned(bytes[offset]) << 8) | unsigned(bytes[offset + 1]);
            if (length < 2 || offset + length > bytes.length) {
                throw invalidImage();
            }

            if (isStartOfFrame(marker)) {
                if (length < 7) {
                    throw invalidImage();
                }
                int height = (unsigned(bytes[offset + 3]) << 8) | unsigned(bytes[offset + 4]);
                int width = (unsigned(bytes[offset + 5]) << 8) | unsigned(bytes[offset + 6]);
                return new Dimensions(width, height);
            }

            offset += length;
        }

        throw invalidImage();
    }

    private boolean isStartOfFrame(int marker) {
        return switch (marker) {
            case 0xC0, 0xC1, 0xC2, 0xC3,
                    0xC5, 0xC6, 0xC7,
                    0xC9, 0xCA, 0xCB,
                    0xCD, 0xCE, 0xCF -> true;
            default -> false;
        };
    }

    private int readIntBigEndian(byte[] bytes, int offset) {
        return (unsigned(bytes[offset]) << 24)
                | (unsigned(bytes[offset + 1]) << 16)
                | (unsigned(bytes[offset + 2]) << 8)
                | unsigned(bytes[offset + 3]);
    }

    private int unsigned(byte value) {
        return Byte.toUnsignedInt(value);
    }

    private void validateDimensions(Dimensions dimensions) {
        if (dimensions.width() <= 0 || dimensions.height() <= 0
                || dimensions.width() > MAX_DIMENSION || dimensions.height() > MAX_DIMENSION
                || (long) dimensions.width() * dimensions.height() > MAX_PIXEL_COUNT) {
            throw new IllegalArgumentException("Payment proof image dimensions are invalid");
        }
    }

    private IllegalArgumentException invalidImage() {
        return new IllegalArgumentException("The payment proof file is not a valid image");
    }

    private record Dimensions(int width, int height) {
    }

    public record ValidatedPaymentProof(
            String originalFileName,
            String contentType,
            Long fileSize,
            String sha256,
            byte[] bytes,
            int width,
            int height
    ) {
    }
}
