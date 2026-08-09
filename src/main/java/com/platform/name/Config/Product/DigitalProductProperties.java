package com.platform.name.Config.Product;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "platform.products.digital")
public class DigitalProductProperties {
    private String encryptionKey = "";
    private int maximumCodesPerProduct = 10000;
    private int maximumCodesPerRequest = 1000;
    private int maximumCodeLength = 500;

    public String getEncryptionKey() {
        return encryptionKey;
    }

    public void setEncryptionKey(String encryptionKey) {
        this.encryptionKey = encryptionKey;
    }

    public int getMaximumCodesPerProduct() {
        return maximumCodesPerProduct;
    }

    public void setMaximumCodesPerProduct(int maximumCodesPerProduct) {
        this.maximumCodesPerProduct = maximumCodesPerProduct;
    }

    public int getMaximumCodesPerRequest() {
        return maximumCodesPerRequest;
    }

    public void setMaximumCodesPerRequest(int maximumCodesPerRequest) {
        this.maximumCodesPerRequest = maximumCodesPerRequest;
    }

    public int getMaximumCodeLength() {
        return maximumCodeLength;
    }

    public void setMaximumCodeLength(int maximumCodeLength) {
        this.maximumCodeLength = maximumCodeLength;
    }
}
