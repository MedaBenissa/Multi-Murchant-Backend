package com.platform.name.Integration.ErpNext.EzonePay;

import com.platform.name.Buisness.Exceptions.Integration.EzonePayIntegrationException;
import com.platform.name.Buisness.Exceptions.Merchant.MerchantNotFoundException;
import com.platform.name.Config.EzonePay.EzonePayIntegrationProperties;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayConnectionStatus;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.EzonePayPaymentStatus;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.ConnectEzonePayRequest;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayConnectionResponse;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.EzonePayPaymentMethodResponse;
import com.platform.name.Domain.Integration.ErpNext.EzonePay.RR.UpdateEzonePaySettingsRequest;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayConnectionEntity;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayConnectionRepository;
import com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay.EzonePayPaymentRepository;
import com.platform.name.Persistence.Entity.Merchant.MerchantRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class EzonePayConnectionService {
    private static final int PAID_EVENT = 2;
    private static final Set<EzonePayPaymentStatus> ACTIVE_PAYMENT_STATUSES = Set.of(
            EzonePayPaymentStatus.Creating,
            EzonePayPaymentStatus.AwaitingPayment,
            EzonePayPaymentStatus.VerificationRequired
    );

    private final EzonePayMerchantAccessService accessService;
    private final MerchantRepository merchantRepository;
    private final EzonePayConnectionRepository connectionRepository;
    private final EzonePayPaymentRepository paymentRepository;
    private final EzonePayClient client;
    private final EzonePaySecretCipher cipher;
    private final EzonePayIntegrationProperties properties;
    private final ObjectMapper objectMapper;

    public EzonePayConnectionService(
            EzonePayMerchantAccessService accessService,
            MerchantRepository merchantRepository,
            EzonePayConnectionRepository connectionRepository,
            EzonePayPaymentRepository paymentRepository,
            EzonePayClient client,
            EzonePaySecretCipher cipher,
            EzonePayIntegrationProperties properties,
            ObjectMapper objectMapper
    ) {
        this.accessService = accessService;
        this.merchantRepository = merchantRepository;
        this.connectionRepository = connectionRepository;
        this.paymentRepository = paymentRepository;
        this.client = client;
        this.cipher = cipher;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public EzonePayConnectionResponse connect(
            Long merchantId,
            String authProviderSubject,
            ConnectEzonePayRequest request
    ) {
        accessService.requireAdministrator(merchantId, authProviderSubject);
        merchantRepository.findById(merchantId)
                .orElseThrow(() -> new MerchantNotFoundException("Merchant not found"));
        String apiKey = validateApiKey(request == null ? null : request.apiKey());
        EzonePayConnectionEntity existingConnection = connectionRepository.findByMerchantId(merchantId).orElse(null);
        if (existingConnection != null
                && paymentRepository.existsByMerchantIdAndStatusIn(merchantId, ACTIVE_PAYMENT_STATUSES)) {
            throw new EzonePayIntegrationException(
                    HttpStatus.CONFLICT,
                    "EZONE_PAY_ACTIVE_PAYMENTS_EXIST",
                    "Resolve or let active Ezone Pay payment links expire before replacing the API key"
            );
        }

        List<EzonePayPaymentMethodResponse> methods =
                parsePaymentMethods(client.paymentMethods(apiKey));

        EzonePayConnectionEntity connection = existingConnection == null
                ? EzonePayConnectionEntity.builder()
                        .merchantId(merchantId)
                        .webhookCallbackToken(cipher.newPublicToken())
                        .excludedPaymentMethodIdsJson("[]")
                        .build()
                : existingConnection;

        connection.setBaseUrl(properties.getBaseUrl().toString());
        connection.setEncryptedApiKey(cipher.encrypt(apiKey, apiKeyAad(merchantId)));
        connection.setApiKeyPrefix(apiKeyPrefix(apiKey));
        connection.setPaymentMethodsJson(write(methods));
        sanitizeExcludedMethods(connection, methods);
        connection.setLastVerifiedAt(Instant.now());
        connection.setLastErrorCode(null);
        connection.setLastErrorMessage(null);

        configureWebhook(connection, apiKey, true);
        return response(connectionRepository.save(connection));
    }

    @Transactional(readOnly = true)
    public EzonePayConnectionResponse get(Long merchantId, String authProviderSubject) {
        accessService.requireAdministrator(merchantId, authProviderSubject);
        return connectionRepository.findByMerchantId(merchantId)
                .map(this::response)
                .orElseGet(this::disconnectedResponse);
    }

    public EzonePayConnectionResponse verify(Long merchantId, String authProviderSubject) {
        accessService.requireAdministrator(merchantId, authProviderSubject);
        EzonePayConnectionEntity connection = requireConnection(merchantId);
        String apiKey = apiKey(connection);
        try {
            List<EzonePayPaymentMethodResponse> methods =
                    parsePaymentMethods(client.paymentMethods(apiKey));

            connection.setPaymentMethodsJson(write(methods));
            sanitizeExcludedMethods(connection, methods);
            connection.setLastVerifiedAt(Instant.now());
            connection.setLastErrorCode(null);
            connection.setLastErrorMessage(null);
            configureWebhook(connection, apiKey, false);
        } catch (EzonePayIntegrationException exception) {
            if ("EZONE_PAY_CREDENTIALS_REJECTED".equals(exception.getErrorCode())) {
                connection.setStatus(EzonePayConnectionStatus.InvalidCredentials);
            } else if (exception.getErrorCode() != null && exception.getErrorCode().startsWith("EZONE_PAY_WEBHOOK")) {
                connection.setStatus(EzonePayConnectionStatus.WebhookConfigurationRequired);
            } else {
                connection.setStatus(EzonePayConnectionStatus.Unavailable);
            }
            connection.setLastErrorCode(exception.getErrorCode());
            connection.setLastErrorMessage(truncate(exception.getReason(), 500));
        }
        return response(connectionRepository.save(connection));
    }

    @Transactional
    public EzonePayConnectionResponse updateSettings(
            Long merchantId,
            String authProviderSubject,
            UpdateEzonePaySettingsRequest request
    ) {
        accessService.requireAdministrator(merchantId, authProviderSubject);
        EzonePayConnectionEntity connection = requireConnection(merchantId);
        Set<Integer> available = paymentMethods(connection).stream()
                .map(EzonePayPaymentMethodResponse::id)
                .collect(Collectors.toSet());
        LinkedHashSet<Integer> excluded = new LinkedHashSet<>();
        if (request != null && request.excludedPaymentMethodIds() != null) {
            for (Integer id : request.excludedPaymentMethodIds()) {
                if (id == null || id <= 0 || !available.contains(id)) {
                    throw new EzonePayIntegrationException(
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            "EZONE_PAY_INVALID_PAYMENT_METHOD",
                            "An excluded Ezone Pay payment method is invalid"
                    );
                }
                excluded.add(id);
            }
        }
        long enabledOnlineMethods = paymentMethods(connection).stream()
                .filter(EzonePayPaymentMethodResponse::online)
                .map(EzonePayPaymentMethodResponse::id)
                .filter(id -> !excluded.contains(id))
                .count();
        if (enabledOnlineMethods == 0) {
            throw new EzonePayIntegrationException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "EZONE_PAY_PAYMENT_METHOD_REQUIRED",
                    "At least one online Ezone Pay payment method must remain enabled"
            );
        }
        connection.setExcludedPaymentMethodIdsJson(write(new ArrayList<>(excluded)));
        return response(connectionRepository.save(connection));
    }

    public EzonePayConnectionResponse testWebhook(Long merchantId, String authProviderSubject) {
        accessService.requireAdministrator(merchantId, authProviderSubject);
        EzonePayConnectionEntity connection = requireCheckoutReadyConnection(merchantId);
        client.testWebhook(apiKey(connection), PAID_EVENT);
        return response(connection);
    }

    @Transactional
    public void disconnect(Long merchantId, String authProviderSubject) {
        accessService.requireAdministrator(merchantId, authProviderSubject);
        if (paymentRepository.existsByMerchantIdAndStatusIn(merchantId, ACTIVE_PAYMENT_STATUSES)) {
            throw new EzonePayIntegrationException(
                    HttpStatus.CONFLICT,
                    "EZONE_PAY_ACTIVE_PAYMENTS_EXIST",
                    "Resolve or cancel active Ezone Pay orders before disconnecting the integration"
            );
        }
        connectionRepository.findByMerchantId(merchantId).ifPresent(connection -> {
            // Keep encrypted credentials and the audit relation so historical payments
            // remain reconcilable if support needs them. Checkout and webhook intake are
            // disabled immediately, and reconnecting rotates the webhook secret.
            connection.setStatus(EzonePayConnectionStatus.Disabled);
            connection.setWebhookActive(false);
            connection.setLastErrorCode(null);
            connection.setLastErrorMessage(null);
        });
    }

    @Transactional(readOnly = true)
    public boolean checkoutReady(Long merchantId) {
        return connectionRepository.findByMerchantId(merchantId)
                .map(this::isCheckoutReady)
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public Optional<EzonePayConnectionEntity> findCheckoutReady(Long merchantId) {
        return connectionRepository.findByMerchantId(merchantId).filter(this::isCheckoutReady);
    }

    @Transactional(readOnly = true)
    public EzonePayConnectionEntity requireCheckoutReadyConnection(Long merchantId) {
        return findCheckoutReady(merchantId).orElseThrow(() -> new EzonePayIntegrationException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "EZONE_PAY_NOT_CONNECTED",
                "Ezone Pay is not connected and ready for this store"
        ));
    }

    @Transactional(readOnly = true)
    public EzonePayConnectionEntity requireConnection(Long merchantId) {
        return connectionRepository.findByMerchantId(merchantId).orElseThrow(() -> new EzonePayIntegrationException(
                HttpStatus.NOT_FOUND,
                "EZONE_PAY_NOT_CONNECTED",
                "Ezone Pay is not connected for this merchant"
        ));
    }

    public String apiKey(EzonePayConnectionEntity connection) {
        return cipher.decrypt(connection.getEncryptedApiKey(), apiKeyAad(connection.getMerchantId()));
    }

    public String webhookSecret(EzonePayConnectionEntity connection) {
        return cipher.decrypt(connection.getEncryptedWebhookSecret(), webhookAad(connection.getMerchantId()));
    }

    public List<EzonePayPaymentMethodResponse> paymentMethods(EzonePayConnectionEntity connection) {
        try {
            return objectMapper.readValue(
                    connection.getPaymentMethodsJson(),
                    new TypeReference<List<EzonePayPaymentMethodResponse>>() {}
            );
        } catch (Exception exception) {
            return List.of();
        }
    }

    public List<Integer> excludedPaymentMethodIds(EzonePayConnectionEntity connection) {
        try {
            return objectMapper.readValue(
                    connection.getExcludedPaymentMethodIdsJson(),
                    new TypeReference<List<Integer>>() {}
            );
        } catch (Exception exception) {
            return List.of();
        }
    }

    public List<EzonePayPaymentMethodResponse> enabledOnlinePaymentMethods(EzonePayConnectionEntity connection) {
        Set<Integer> excluded = excludedPaymentMethodIds(connection).stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return paymentMethods(connection).stream()
                .filter(EzonePayPaymentMethodResponse::online)
                .filter(method -> !excluded.contains(method.id()))
                .toList();
    }

    public URI callbackUrl(String token) {
        URI base = properties.getPublicApiBaseUrl();
        if (base == null || base.getScheme() == null || base.getHost() == null
                || !"https".equalsIgnoreCase(base.getScheme())) {
            return null;
        }
        String normalized = base.toString().replaceAll("/+$", "");
        return URI.create(normalized + "/api/public/webhooks/ezone-pay/" + token);
    }

    private boolean isCheckoutReady(EzonePayConnectionEntity connection) {
        return connection.getStatus() == EzonePayConnectionStatus.Connected
                && connection.isWebhookActive()
                && connection.getEncryptedWebhookSecret() != null
                && callbackUrl(connection.getWebhookCallbackToken()) != null
                && !enabledOnlinePaymentMethods(connection).isEmpty();
    }

    private EzonePayConnectionResponse response(EzonePayConnectionEntity connection) {
        URI callback = callbackUrl(connection.getWebhookCallbackToken());
        return new EzonePayConnectionResponse(
                connection.getStatus() != EzonePayConnectionStatus.Disabled,
                isCheckoutReady(connection),
                connection.getStatus(),
                connection.getApiKeyPrefix(),
                connection.isWebhookActive(),
                callback == null ? null : callback.toString(),
                paymentMethods(connection),
                excludedPaymentMethodIds(connection),
                connection.getLastVerifiedAt(),
                connection.getLastReconciledAt(),
                connection.getLastErrorCode(),
                connection.getLastErrorMessage()
        );
    }

    private EzonePayConnectionResponse disconnectedResponse() {
        return new EzonePayConnectionResponse(
                false, false, EzonePayConnectionStatus.Disabled, null, false, null,
                List.of(), List.of(), null, null, null, null
        );
    }

    private boolean authorizedResponse(JsonNode root) {
        JsonNode value = EzonePayJson.unwrap(root);
        if (value == null || value.isNull() || value.isMissingNode()) return false;
        if (value.isBoolean()) return value.asBoolean();
        Boolean authorized = EzonePayJson.bool(value, "authorized", "Authorized", "success", "Success");
        return Boolean.TRUE.equals(authorized);
    }

    private List<EzonePayPaymentMethodResponse> parsePaymentMethods(JsonNode root) {
        List<EzonePayPaymentMethodResponse> result = new ArrayList<>();
        for (JsonNode item : EzonePayJson.items(root)) {
            Integer id = EzonePayJson.intValue(item, "Id", "id");
            if (id == null || id <= 0) continue;
            Boolean online = EzonePayJson.bool(item, "IsOnline", "isOnline");
            result.add(new EzonePayPaymentMethodResponse(
                    id,
                    Optional.ofNullable(EzonePayJson.text(item, "Name", "name")).orElse("Ezone Pay"),
                    EzonePayJson.text(item, "LogoUrl", "logoUrl", "logoURL"),
                    Boolean.TRUE.equals(online),
                    EzonePayJson.text(item, "Method", "method", "Code", "code")
            ));
        }
        if (result.isEmpty()) {
            throw new EzonePayIntegrationException(
                    HttpStatus.BAD_GATEWAY,
                    "EZONE_PAY_PAYMENT_METHODS_UNAVAILABLE",
                    "Ezone Pay did not return any usable payment methods"
            );
        }
        return result;
    }

    private void configureWebhook(
            EzonePayConnectionEntity connection,
            String apiKey,
            boolean forceRefresh
    ) {
        URI callback = callbackUrl(connection.getWebhookCallbackToken());
        if (callback == null) {
            connection.setStatus(EzonePayConnectionStatus.WebhookConfigurationRequired);
            connection.setWebhookActive(false);
            connection.setLastErrorCode("EZONE_PAY_WEBHOOK_URL_NOT_CONFIGURED");
            connection.setLastErrorMessage("Configure a public HTTPS API URL before enabling Ezone Pay checkout");
            return;
        }

        boolean callbackChanged = connection.getWebhookCallbackUrl() == null
                || !connection.getWebhookCallbackUrl().equals(callback.toString());
        boolean subscriptionMissing = connection.getEncryptedWebhookSecret() == null
                || !connection.isWebhookActive();
        if (!forceRefresh && !callbackChanged && !subscriptionMissing) {
            connection.setStatus(EzonePayConnectionStatus.Connected);
            return;
        }

        JsonNode subscription = EzonePayJson.unwrap(client.subscribeWebhook(
                apiKey,
                java.util.Map.of("Url", callback.toString(), "Event", PAID_EVENT)
        ));
        String subscriptionId = EzonePayJson.text(subscription, "Id", "id", "WebhookId", "webhookId");
        String secret = EzonePayJson.text(subscription, "SecretKey", "secretKey", "Secret", "secret");
        Boolean active = EzonePayJson.bool(subscription, "IsActive", "isActive", "Active", "active");

        if (secret == null) {
            throw new EzonePayIntegrationException(
                    HttpStatus.BAD_GATEWAY,
                    "EZONE_PAY_INVALID_WEBHOOK_RESPONSE",
                    "Ezone Pay did not return the webhook signing secret"
            );
        }

        connection.setWebhookSubscriptionId(subscriptionId);
        connection.setEncryptedWebhookSecret(cipher.encrypt(secret, webhookAad(connection.getMerchantId())));
        connection.setWebhookCallbackUrl(callback.toString());
        connection.setWebhookActive(active == null || active);
        connection.setStatus(connection.isWebhookActive()
                ? EzonePayConnectionStatus.Connected
                : EzonePayConnectionStatus.WebhookConfigurationRequired);
        if (!connection.isWebhookActive()) {
            connection.setLastErrorCode("EZONE_PAY_WEBHOOK_INACTIVE");
            connection.setLastErrorMessage("Ezone Pay created the webhook subscription but did not activate it");
        }
    }

    private void sanitizeExcludedMethods(
            EzonePayConnectionEntity connection,
            List<EzonePayPaymentMethodResponse> methods
    ) {
        Set<Integer> available = methods.stream()
                .map(EzonePayPaymentMethodResponse::id)
                .collect(Collectors.toSet());
        Set<Integer> online = methods.stream()
                .filter(EzonePayPaymentMethodResponse::online)
                .map(EzonePayPaymentMethodResponse::id)
                .collect(Collectors.toSet());
        LinkedHashSet<Integer> sanitized = excludedPaymentMethodIds(connection).stream()
                .filter(available::contains)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (!online.isEmpty() && online.stream().allMatch(sanitized::contains)) {
            sanitized.clear();
        }
        connection.setExcludedPaymentMethodIdsJson(write(new ArrayList<>(sanitized)));
    }

    private String validateApiKey(String value) {
        String key = value == null ? "" : value.trim();
        if (!key.matches("epk_[A-Za-z0-9_-]{8}\\.[A-Za-z0-9_-]{43}")) {
            throw new EzonePayIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "EZONE_PAY_INVALID_API_KEY",
                    "Enter a valid Ezone Pay API key"
            );
        }
        return key;
    }

    private String apiKeyPrefix(String apiKey) {
        int dot = apiKey.indexOf('.');
        return dot > 0 ? apiKey.substring(0, dot) : apiKey.substring(0, Math.min(apiKey.length(), 16));
    }

    private String apiKeyAad(Long merchantId) {
        return "ezone-pay:merchant:" + merchantId + ":api-key";
    }

    private String webhookAad(Long merchantId) {
        return "ezone-pay:merchant:" + merchantId + ":webhook-secret";
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Ezone Pay settings could not be stored", exception);
        }
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.substring(0, Math.min(value.length(), max));
    }
}
