package com.platform.name.Buisness.Order;

import com.platform.name.Config.CustomerDelivery.CustomerDeliveryProperties;
import com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpResponse;
import com.platform.name.Domain.Order.OrderPublicRR.PublicDigitalDeliveryOtpVerificationResponse;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Domain.Product.ProductType;
import com.platform.name.Persistence.Entity.Order.DigitalDeliveryOtpChallengeEntity;
import com.platform.name.Persistence.Entity.Order.DigitalDeliveryOtpChallengeRepository;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Buisness.ProductService.Digital.DigitalProductCodeCipher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class DigitalDeliveryOtpService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final DigitalDeliveryOtpChallengeRepository repository;
    private final CustomerDeliveryProperties properties;
    private final CustomerDeliveryEmailService emailService;
    private final DigitalProductCodeCipher cipher;

    public DigitalDeliveryOtpService(
            DigitalDeliveryOtpChallengeRepository repository,
            CustomerDeliveryProperties properties,
            CustomerDeliveryEmailService emailService,
            DigitalProductCodeCipher cipher
    ) {
        this.repository = repository;
        this.properties = properties;
        this.emailService = emailService;
        this.cipher = cipher;
    }

    public PublicDigitalDeliveryOtpResponse sendCode(
            OrderEntity order,
            String merchantName,
            String merchantSlug,
            String orderAccessToken
    ) {
        requireEligible(order);
        emailService.requireReady();
        Instant now = Instant.now();
        DigitalDeliveryOtpChallengeEntity challenge = repository.findByOrderIdForUpdate(order.getId())
                .orElseGet(() -> DigitalDeliveryOtpChallengeEntity.builder().order(order).build());

        if (challenge.getSendWindowStartedAt() == null
                || !challenge.getSendWindowStartedAt().plus(Duration.ofDays(1)).isAfter(now)) {
            challenge.setSendWindowStartedAt(now);
            challenge.setSentCount(0);
        }
        if (challenge.getSentCount() >= properties.getMaximumOtpSendsPerDay()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many verification codes requested");
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        Instant expiresAt = now.plus(properties.getOtpTtl());
        challenge.setCodeHmac(codeMac(order.getId(), code));
        challenge.setExpiresAt(expiresAt);
        challenge.setAttemptCount(0);
        challenge.setVerifiedAt(null);
        challenge.setRevealTokenHash(null);
        challenge.setRevealTokenExpiresAt(null);
        challenge.setSentCount(challenge.getSentCount() + 1);
        repository.save(challenge);
        emailService.sendVerificationCode(
                order.getCustomerEmail(), merchantName, merchantSlug, order.getId(), orderAccessToken, code
        );
        return new PublicDigitalDeliveryOtpResponse(expiresAt);
    }

    public PublicDigitalDeliveryOtpVerificationResponse verifyCode(OrderEntity order, String code) {
        requireEligible(order);
        if (code == null || !code.matches("\\d{6}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the six-digit verification code");
        }
        DigitalDeliveryOtpChallengeEntity challenge = repository.findByOrderIdForUpdate(order.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Request a verification code first"));
        Instant now = Instant.now();
        if (!challenge.getExpiresAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The verification code has expired");
        }
        if (challenge.getAttemptCount() >= properties.getMaximumOtpAttempts()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many verification attempts");
        }
        if (!MessageDigest.isEqual(hex(codeMac(order.getId(), code)), hex(challenge.getCodeHmac()))) {
            challenge.setAttemptCount(challenge.getAttemptCount() + 1);
            repository.save(challenge);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The verification code is incorrect");
        }
        String revealToken = cipher.newPublicToken();
        Instant expiresAt = now.plus(properties.getRevealTokenTtl());
        challenge.setVerifiedAt(now);
        challenge.setRevealTokenHash(cipher.sha256(revealToken));
        challenge.setRevealTokenExpiresAt(expiresAt);
        challenge.setCodeHmac("used");
        repository.save(challenge);
        return new PublicDigitalDeliveryOtpVerificationResponse(revealToken, expiresAt);
    }

    public boolean hasValidRevealToken(OrderEntity order, String revealToken) {
        if (revealToken == null || revealToken.isBlank()) return false;
        return repository.findByOrder_Id(order.getId())
                .filter(challenge -> challenge.getRevealTokenHash() != null
                        && challenge.getRevealTokenExpiresAt() != null
                        && challenge.getRevealTokenExpiresAt().isAfter(Instant.now()))
                .map(challenge -> MessageDigest.isEqual(
                        hex(challenge.getRevealTokenHash()),
                        hex(cipher.sha256(revealToken.trim()))
                ))
                .orElse(false);
    }

    public String issueApprovedAccessToken(OrderEntity order) {
        String token = cipher.newPublicToken();
        order.setDigitalDeliveryAccessTokenHash(cipher.sha256(token));
        order.setDigitalDeliveryAccessTokenExpiresAt(Instant.now().plus(properties.getAccessLinkTtl()));
        return token;
    }

    private void requireEligible(OrderEntity order) {
        if (order == null || order.getPaymentStatus() != PaymentStatus.Paid
                || order.getItems() == null || order.getItems().stream().noneMatch(item -> item.getProductType() == ProductType.Digital)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Digital delivery is not available");
        }
    }

    private String codeMac(Long orderId, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(properties.getOtpHmacKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((orderId + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email verification is temporarily unavailable");
        }
    }

    private byte[] hex(String value) { return HexFormat.of().parseHex(value); }
}
