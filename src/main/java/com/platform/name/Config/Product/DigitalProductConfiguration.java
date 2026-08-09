package com.platform.name.Config.Product;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(DigitalProductProperties.class)
public class DigitalProductConfiguration {
}
