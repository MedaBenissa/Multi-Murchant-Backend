package com.platform.name.Persistence.Entity.Payment;

import java.time.Instant;

public interface OrderPaymentProofMetadataProjection {
    String getOriginalFileName();
    String getContentType();
    Long getFileSize();
    Instant getUploadedAt();
    Instant getReviewedAt();
}
