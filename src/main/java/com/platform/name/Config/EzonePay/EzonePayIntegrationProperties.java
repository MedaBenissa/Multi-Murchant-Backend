package com.platform.name.Config.EzonePay;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@ConfigurationProperties(prefix = "platform.integrations.ezone-pay")
public class EzonePayIntegrationProperties {
    private URI baseUrl = URI.create("https://test.ezonepay.ly");
    private String encryptionKey = "";
    private URI publicApiBaseUrl;
    private URI storefrontBaseUrl = URI.create("http://localhost:5173");
    private Duration connectTimeout = Duration.ofSeconds(4);
    private Duration requestTimeout = Duration.ofSeconds(15);
    private Duration paymentLinkTtl = Duration.ofMinutes(30);
    private Duration reconciliationInterval = Duration.ofMinutes(5);
    private Duration publicStatusReconciliationInterval = Duration.ofSeconds(2);
    private boolean requireWebhookForCheckout = true;
    private Duration webhookRetryInterval = Duration.ofMinutes(2);
    private int maxResponseBytes = 2 * 1024 * 1024;
    private int reconciliationBatchSize = 50;
    private int webhookRetryBatchSize = 100;
    private int webhookMaxProcessingAttempts = 5;
    private Map<String, Integer> currencyIds = new LinkedHashMap<>(Map.of("LYD", 1, "USD", 2));

    public URI getBaseUrl() { return baseUrl; }
    public void setBaseUrl(URI baseUrl) { this.baseUrl = baseUrl; }
    public String getEncryptionKey() { return encryptionKey; }
    public void setEncryptionKey(String encryptionKey) { this.encryptionKey = encryptionKey; }
    public URI getPublicApiBaseUrl() { return publicApiBaseUrl; }
    public void setPublicApiBaseUrl(URI publicApiBaseUrl) { this.publicApiBaseUrl = publicApiBaseUrl; }
    public URI getStorefrontBaseUrl() { return storefrontBaseUrl; }
    public void setStorefrontBaseUrl(URI storefrontBaseUrl) { this.storefrontBaseUrl = storefrontBaseUrl; }
    public Duration getConnectTimeout() { return connectTimeout; }
    public void setConnectTimeout(Duration connectTimeout) { this.connectTimeout = connectTimeout; }
    public Duration getRequestTimeout() { return requestTimeout; }
    public void setRequestTimeout(Duration requestTimeout) { this.requestTimeout = requestTimeout; }
    public Duration getPaymentLinkTtl() { return paymentLinkTtl; }
    public void setPaymentLinkTtl(Duration paymentLinkTtl) { this.paymentLinkTtl = paymentLinkTtl; }
    public Duration getReconciliationInterval() { return reconciliationInterval; }
    public void setReconciliationInterval(Duration reconciliationInterval) { this.reconciliationInterval = reconciliationInterval; }
    public Duration getPublicStatusReconciliationInterval() { return publicStatusReconciliationInterval; }
    public void setPublicStatusReconciliationInterval(Duration publicStatusReconciliationInterval) {
        this.publicStatusReconciliationInterval = publicStatusReconciliationInterval == null
                ? Duration.ofSeconds(2)
                : publicStatusReconciliationInterval;
    }
    public boolean isRequireWebhookForCheckout() { return requireWebhookForCheckout; }
    public void setRequireWebhookForCheckout(boolean requireWebhookForCheckout) {
        this.requireWebhookForCheckout = requireWebhookForCheckout;
    }
    public Duration getWebhookRetryInterval() { return webhookRetryInterval; }
    public void setWebhookRetryInterval(Duration webhookRetryInterval) { this.webhookRetryInterval = webhookRetryInterval; }
    public int getMaxResponseBytes() { return maxResponseBytes; }
    public void setMaxResponseBytes(int maxResponseBytes) { this.maxResponseBytes = maxResponseBytes; }
    public int getReconciliationBatchSize() { return reconciliationBatchSize; }
    public void setReconciliationBatchSize(int reconciliationBatchSize) { this.reconciliationBatchSize = reconciliationBatchSize; }
    public int getWebhookRetryBatchSize() { return webhookRetryBatchSize; }
    public void setWebhookRetryBatchSize(int webhookRetryBatchSize) { this.webhookRetryBatchSize = webhookRetryBatchSize; }
    public int getWebhookMaxProcessingAttempts() { return webhookMaxProcessingAttempts; }
    public void setWebhookMaxProcessingAttempts(int webhookMaxProcessingAttempts) { this.webhookMaxProcessingAttempts = webhookMaxProcessingAttempts; }
    public Map<String, Integer> getCurrencyIds() { return currencyIds; }
    public void setCurrencyIds(Map<String, Integer> currencyIds) { this.currencyIds = currencyIds == null ? new LinkedHashMap<>() : new LinkedHashMap<>(currencyIds); }
}
