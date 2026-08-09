package com.platform.name.Integration.ErpNext.EzonePay;

import com.platform.name.Buisness.Exceptions.Integration.EzonePayIntegrationException;
import com.platform.name.Config.EzonePay.EzonePayIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayWebhookProcessingStatus;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayConnectionRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayWebhookEventEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayWebhookEventRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;

@Service
public class EzonePayWebhookService {
    private static final int PAID_EVENT = 2;
    private static final int MAX_PAYLOAD_BYTES = 128 * 1024;

    private final EzonePayConnectionRepository connectionRepository;
    private final EzonePayWebhookEventRepository eventRepository;
    private final EzonePayConnectionService connectionService;
    private final EzonePaySecretCipher cipher;
    private final EzonePayIntegrationProperties properties;
    private final ObjectMapper objectMapper;

    public EzonePayWebhookService(
            EzonePayConnectionRepository connectionRepository,
            EzonePayWebhookEventRepository eventRepository,
            EzonePayConnectionService connectionService,
            EzonePaySecretCipher cipher,
            EzonePayIntegrationProperties properties,
            ObjectMapper objectMapper
    ) {
        this.connectionRepository = connectionRepository;
        this.eventRepository = eventRepository;
        this.connectionService = connectionService;
        this.cipher = cipher;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ReceivedWebhook receive(String callbackToken, String signature, byte[] rawBody) {
        if (callbackToken == null || !callbackToken.matches("[A-Za-z0-9_-]{32,80}")) throw notFound();
        EzonePayConnectionEntity connection = connectionRepository.findByWebhookCallbackToken(callbackToken)
                .orElseThrow(this::notFound);
        if (!connection.isWebhookActive() || connection.getEncryptedWebhookSecret() == null) throw notFound();
        if (rawBody == null || rawBody.length == 0 || rawBody.length > MAX_PAYLOAD_BYTES) {
            throw new EzonePayIntegrationException(HttpStatus.BAD_REQUEST, "EZONE_PAY_INVALID_WEBHOOK", "The webhook payload is invalid");
        }
        if (!verifySignature(rawBody, signature, connectionService.webhookSecret(connection))) {
            throw new EzonePayIntegrationException(HttpStatus.UNAUTHORIZED, "EZONE_PAY_INVALID_SIGNATURE", "The webhook signature is invalid");
        }

        JsonNode payload;
        try {
            payload = objectMapper.readTree(rawBody);
        } catch (Exception exception) {
            throw new EzonePayIntegrationException(HttpStatus.BAD_REQUEST, "EZONE_PAY_INVALID_WEBHOOK_JSON", "The webhook payload is not valid JSON");
        }
        Integer eventType = EzonePayJson.intValue(payload, "event", "Event");
        Long transactionId = EzonePayJson.longValue(payload, "transactionId", "TransactionId");
        String transactionType = EzonePayJson.text(payload, "transactionType", "TransactionType");
        String orderReference = EzonePayJson.text(payload, "orderReference", "OrderReference");
        if (eventType == null || eventType != PAID_EVENT || transactionId == null || transactionId <= 0) {
            throw new EzonePayIntegrationException(HttpStatus.BAD_REQUEST, "EZONE_PAY_UNSUPPORTED_WEBHOOK", "The webhook event is not supported");
        }
        if (transactionType != null && !transactionType.equalsIgnoreCase("online")) {
            throw new EzonePayIntegrationException(HttpStatus.BAD_REQUEST, "EZONE_PAY_UNSUPPORTED_TRANSACTION_TYPE", "Only online Ezone Pay transactions are supported");
        }

        EzonePayWebhookEventEntity existing = eventRepository
                .findByConnectionIdAndEventTypeAndTransactionId(connection.getId(), eventType, transactionId)
                .orElse(null);
        if (existing != null) return new ReceivedWebhook(existing.getId(), true);

        EzonePayWebhookEventEntity event = EzonePayWebhookEventEntity.builder()
                .connectionId(connection.getId())
                .merchantId(connection.getMerchantId())
                .eventType(eventType)
                .transactionId(transactionId)
                .orderReference(truncate(orderReference, 160))
                .payloadSha256(cipher.sha256(new String(rawBody, StandardCharsets.UTF_8)))
                .rawPayload(new String(rawBody, StandardCharsets.UTF_8))
                .status(EzonePayWebhookProcessingStatus.Received)
                .attemptCount(0)
                .nextAttemptAt(Instant.now())
                .build();
        try {
            event = eventRepository.saveAndFlush(event);
            return new ReceivedWebhook(event.getId(), false);
        } catch (DataIntegrityViolationException exception) {
            EzonePayWebhookEventEntity duplicate = eventRepository
                    .findByConnectionIdAndEventTypeAndTransactionId(connection.getId(), eventType, transactionId)
                    .orElseThrow(() -> exception);
            return new ReceivedWebhook(duplicate.getId(), true);
        }
    }

    @Transactional(readOnly = true)
    public List<Long> retryableEventIds() {
        return eventRepository.findByStatusInAndNextAttemptAtBeforeOrderByReceivedAtAsc(
                Set.of(
                        EzonePayWebhookProcessingStatus.Received,
                        EzonePayWebhookProcessingStatus.Failed,
                        EzonePayWebhookProcessingStatus.Processing
                ),
                Instant.now(),
                PageRequest.of(0, Math.max(1, Math.min(properties.getWebhookRetryBatchSize(), 500)))
        ).stream().filter(value -> value.getAttemptCount() < properties.getWebhookMaxProcessingAttempts())
                .map(EzonePayWebhookEventEntity::getId).toList();
    }

    private boolean verifySignature(byte[] payload, String signature, String returnedSecret) {
        if (signature == null || signature.isBlank() || returnedSecret == null || returnedSecret.isBlank()) return false;
        byte[] expected;
        try {
            expected = Base64.getDecoder().decode(signature.trim());
        } catch (IllegalArgumentException exception) {
            return false;
        }
        byte[] direct = hmac(payload, returnedSecret.getBytes(StandardCharsets.UTF_8));
        if (MessageDigest.isEqual(expected, direct)) return true;

        // The documentation calls the returned secret Base64-encoded while its
        // examples use the returned text directly. Supporting both keeps the
        // verifier strict without gambling on that contradiction.
        try {
            byte[] decodedSecret = Base64.getDecoder().decode(returnedSecret.trim());
            return decodedSecret.length > 0 && MessageDigest.isEqual(expected, hmac(payload, decodedSecret));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private byte[] hmac(byte[] payload, byte[] key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(payload);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", exception);
        }
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.substring(0, Math.min(value.length(), max));
    }

    private EzonePayIntegrationException notFound() {
        return new EzonePayIntegrationException(HttpStatus.NOT_FOUND, "EZONE_PAY_WEBHOOK_NOT_FOUND", "Webhook endpoint not found");
    }

    public record ReceivedWebhook(Long eventId, boolean duplicate) {
    }
}
