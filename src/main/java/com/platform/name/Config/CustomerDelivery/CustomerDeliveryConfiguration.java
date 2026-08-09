package com.platform.name.Config.CustomerDelivery;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(CustomerDeliveryProperties.class)
public class CustomerDeliveryConfiguration {
}
