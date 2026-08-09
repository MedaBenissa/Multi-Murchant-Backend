package com.platform.name.Config.Subscription;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties(prefix = "platform.subscriptions")
public class PlatformSubscriptionProperties {
    private String currency = "LYD";
    private String ezoneApiKey = "";
    private URI appBaseUrl = URI.create("http://localhost:5173");
    private Duration paymentLinkTtl = Duration.ofMinutes(30);
    private String bankName = "Demo Bank (development only)";
    private String bankAccountHolder = "Platform Commerce";
    private String bankAccountNumber = "0000000000";
    private String bankIban = "";
    private String bankInstructions = "Use your merchant name and subscription payment reference as the transfer reference.";
    private String adminBootstrapClerkSubjects = "";

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getEzoneApiKey() { return ezoneApiKey; }
    public void setEzoneApiKey(String ezoneApiKey) { this.ezoneApiKey = ezoneApiKey; }
    public URI getAppBaseUrl() { return appBaseUrl; }
    public void setAppBaseUrl(URI appBaseUrl) { this.appBaseUrl = appBaseUrl; }
    public Duration getPaymentLinkTtl() { return paymentLinkTtl; }
    public void setPaymentLinkTtl(Duration paymentLinkTtl) { this.paymentLinkTtl = paymentLinkTtl; }
    public String getBankName() { return bankName; }
    public void setBankName(String bankName) { this.bankName = bankName; }
    public String getBankAccountHolder() { return bankAccountHolder; }
    public void setBankAccountHolder(String bankAccountHolder) { this.bankAccountHolder = bankAccountHolder; }
    public String getBankAccountNumber() { return bankAccountNumber; }
    public void setBankAccountNumber(String bankAccountNumber) { this.bankAccountNumber = bankAccountNumber; }
    public String getBankIban() { return bankIban; }
    public void setBankIban(String bankIban) { this.bankIban = bankIban; }
    public String getBankInstructions() { return bankInstructions; }
    public void setBankInstructions(String bankInstructions) { this.bankInstructions = bankInstructions; }
    public String getAdminBootstrapClerkSubjects() { return adminBootstrapClerkSubjects; }
    public void setAdminBootstrapClerkSubjects(String adminBootstrapClerkSubjects) { this.adminBootstrapClerkSubjects = adminBootstrapClerkSubjects; }
}
