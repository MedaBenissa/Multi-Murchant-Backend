package com.platform.name.Config.Storefront;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(StorefrontDomainProperties.class)
public class StorefrontDomainConfiguration {
}
