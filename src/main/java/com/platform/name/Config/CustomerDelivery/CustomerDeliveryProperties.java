package com.platform.name.Config.CustomerDelivery;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties(prefix = "platform.customer-delivery")
public class CustomerDeliveryProperties {
    private boolean emailEnabled;
    private String resendApiKey = "";
    private String resendFromAddress = "";
    private URI storefrontBaseUrl = URI.create("http://localhost:5173");
    private String otpHmacKey = "";
    private Duration otpTtl = Duration.ofMinutes(10);
    private Duration accessLinkTtl = Duration.ofDays(30);
    private Duration revealTokenTtl = Duration.ofMinutes(10);
    private int maximumOtpSendsPerDay = 3;
    private int maximumOtpAttempts = 5;

    public boolean isEmailEnabled() { return emailEnabled; }
    public void setEmailEnabled(boolean emailEnabled) { this.emailEnabled = emailEnabled; }
    public String getResendApiKey() { return resendApiKey; }
    public void setResendApiKey(String resendApiKey) { this.resendApiKey = resendApiKey == null ? "" : resendApiKey.trim(); }
    public String getResendFromAddress() { return resendFromAddress; }
    public void setResendFromAddress(String resendFromAddress) { this.resendFromAddress = resendFromAddress == null ? "" : resendFromAddress.trim(); }
    public URI getStorefrontBaseUrl() { return storefrontBaseUrl; }
    public void setStorefrontBaseUrl(URI storefrontBaseUrl) { this.storefrontBaseUrl = storefrontBaseUrl; }
    public String getOtpHmacKey() { return otpHmacKey; }
    public void setOtpHmacKey(String otpHmacKey) { this.otpHmacKey = otpHmacKey == null ? "" : otpHmacKey.trim(); }
    public Duration getOtpTtl() { return otpTtl; }
    public void setOtpTtl(Duration otpTtl) { this.otpTtl = otpTtl; }
    public Duration getAccessLinkTtl() { return accessLinkTtl; }
    public void setAccessLinkTtl(Duration accessLinkTtl) { this.accessLinkTtl = accessLinkTtl; }
    public Duration getRevealTokenTtl() { return revealTokenTtl; }
    public void setRevealTokenTtl(Duration revealTokenTtl) { this.revealTokenTtl = revealTokenTtl; }
    public int getMaximumOtpSendsPerDay() { return maximumOtpSendsPerDay; }
    public void setMaximumOtpSendsPerDay(int maximumOtpSendsPerDay) { this.maximumOtpSendsPerDay = maximumOtpSendsPerDay; }
    public int getMaximumOtpAttempts() { return maximumOtpAttempts; }
    public void setMaximumOtpAttempts(int maximumOtpAttempts) { this.maximumOtpAttempts = maximumOtpAttempts; }
}
