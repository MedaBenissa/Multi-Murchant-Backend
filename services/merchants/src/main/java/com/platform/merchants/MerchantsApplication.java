package com.platform.merchants;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "com.platform")
@EnableScheduling
public class MerchantsApplication {
    public static void main(String[] args) {
        SpringApplication.run(MerchantsApplication.class, args);
    }
}
