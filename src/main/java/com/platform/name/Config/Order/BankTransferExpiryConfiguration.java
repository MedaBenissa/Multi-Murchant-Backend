package com.platform.name.Config.Order;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(BankTransferExpiryProperties.class)
public class BankTransferExpiryConfiguration {
}
