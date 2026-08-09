package com.platform.name.Config.Order;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "platform.orders.bank-transfer-expiry")
public class BankTransferExpiryProperties {
    private boolean enabled = true;
    private Duration after = Duration.ofHours(24);
    private int batchSize = 100;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public Duration getAfter() { return after; }
    public void setAfter(Duration after) { this.after = after; }
    public int getBatchSize() { return batchSize; }
    public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
}
