package com.platform.name.Buisness.Subscription;

import com.platform.name.Buisness.Payment.PaymentProofService;
import com.platform.name.Config.R2.R2Properties;
import com.platform.name.Persistence.Entity.Subscription.SubscriptionPaymentEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SubscriptionPaymentProofService {
    private final PaymentProofService paymentProofService;
    private final S3Client r2S3Client;
    private final R2Properties r2Properties;

    public void attach(SubscriptionPaymentEntity payment, MultipartFile file) {
        if (payment.getProofObjectKey() != null) throw new IllegalStateException("A payment proof has already been uploaded");
        PaymentProofService.ValidatedPaymentProof proof = paymentProofService.validateUpload(file);
        String extension = proof.contentType().equals("image/png") ? "png" : "jpg";
        String key = "private/subscription-proofs/merchant-" + payment.getMerchantId()
                + "/payment-" + payment.getId() + "/" + UUID.randomUUID() + "." + extension;
        try {
            r2S3Client.putObject(PutObjectRequest.builder()
                            .bucket(r2Properties.requirePrivateBucketName())
                            .key(key)
                            .contentType(proof.contentType())
                            .contentDisposition("inline; filename=\"" + proof.originalFileName().replace("\"", "") + "\"")
                            .cacheControl("no-store")
                            .metadata(Map.of("sha256", proof.sha256()))
                            .build(), RequestBody.fromBytes(proof.bytes()));
        } catch (SdkException exception) {
            throw unavailable(exception);
        }
        payment.setProofObjectKey(key);
        payment.setProofFileName(proof.originalFileName());
        payment.setProofContentType(proof.contentType());
        payment.setProofFileSize(proof.fileSize());
        payment.setProofSha256(proof.sha256());
    }

    public byte[] load(SubscriptionPaymentEntity payment) {
        if (payment.getProofObjectKey() == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment proof not found");
        try {
            return r2S3Client.getObjectAsBytes(GetObjectRequest.builder().bucket(r2Properties.requirePrivateBucketName())
                    .key(payment.getProofObjectKey()).build()).asByteArray();
        } catch (SdkException exception) {
            throw unavailable(exception);
        }
    }

    public void delete(SubscriptionPaymentEntity payment) {
        if (payment.getProofObjectKey() == null) {
            return;
        }

        try {
            r2S3Client.deleteObject(
                    DeleteObjectRequest.builder()
                            .bucket(r2Properties.requirePrivateBucketName())
                            .key(payment.getProofObjectKey())
                            .build()
            );
        } catch (SdkException exception) {
            throw unavailable(exception);
        }
    }

    private ResponseStatusException unavailable(Exception ignored) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Payment proof storage is temporarily unavailable");
    }
}
