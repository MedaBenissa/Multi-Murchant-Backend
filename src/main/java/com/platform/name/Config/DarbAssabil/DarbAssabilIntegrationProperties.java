package com.platform.name.Config.DarbAssabil;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties(prefix = "platform.integrations.darb-assabil")
public class DarbAssabilIntegrationProperties {
    private URI baseUrl = URI.create("https://v2.sabil.ly");
    private String apiVersion = "1.0.0";
    private String encryptionKey = "";
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration requestTimeout = Duration.ofSeconds(10);
    private int maxResponseBytes = 2 * 1024 * 1024;
    private Duration referenceCacheTtl = Duration.ofMinutes(15);

    public URI getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(URI baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiVersion() {
        return apiVersion;
    }

    public void setApiVersion(String apiVersion) {
        this.apiVersion = apiVersion;
    }

    public String getEncryptionKey() {
        return encryptionKey;
    }

    public void setEncryptionKey(String encryptionKey) {
        this.encryptionKey = encryptionKey;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getRequestTimeout() {
        return requestTimeout;
    }

    public void setRequestTimeout(Duration requestTimeout) {
        this.requestTimeout = requestTimeout;
    }

    public int getMaxResponseBytes() {
        return maxResponseBytes;
    }

    public void setMaxResponseBytes(int maxResponseBytes) {
        this.maxResponseBytes = maxResponseBytes;
    }

    public Duration getReferenceCacheTtl() {
        return referenceCacheTtl;
    }

    public void setReferenceCacheTtl(Duration referenceCacheTtl) {
        this.referenceCacheTtl = referenceCacheTtl;
    }
}
