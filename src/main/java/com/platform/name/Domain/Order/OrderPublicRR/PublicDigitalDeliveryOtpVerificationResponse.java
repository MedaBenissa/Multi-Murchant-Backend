package com.platform.name.Domain.Order.OrderPublicRR;

import java.time.Instant;

public record PublicDigitalDeliveryOtpVerificationResponse(String revealToken, Instant expiresAt) {
}
