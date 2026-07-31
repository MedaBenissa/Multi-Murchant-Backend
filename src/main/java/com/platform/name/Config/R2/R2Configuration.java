package com.platform.name.Config.R2;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@EnableConfigurationProperties(
        R2Properties.class
)
public class R2Configuration {

    @Bean
    public S3Configuration r2S3Configuration() {
        return S3Configuration.builder()
                .pathStyleAccessEnabled(true)
                .chunkedEncodingEnabled(false)
                .build();
    }

    @Bean(destroyMethod = "close")
    public S3Client r2S3Client(R2Properties properties, S3Configuration r2S3Configuration) {
        AwsBasicCredentials credentials = AwsBasicCredentials.create(properties.accessKeyId(), properties.secretAccessKey());

        return S3Client.builder().endpointOverride(properties.endpointUri())
                .credentialsProvider(StaticCredentialsProvider.create(credentials))
                .region(Region.of("auto"))
                .serviceConfiguration(r2S3Configuration)
                .build();
    }

    @Bean(destroyMethod = "close")
    public S3Presigner r2S3Presigner(R2Properties properties, S3Configuration r2S3Configuration) {
        AwsBasicCredentials credentials = AwsBasicCredentials.create(properties.accessKeyId(), properties.secretAccessKey());

        return S3Presigner.builder()
                .endpointOverride(properties.endpointUri())
                .credentialsProvider(StaticCredentialsProvider.create(credentials))
                .region(Region.of("auto"))
                .serviceConfiguration(r2S3Configuration)
                .build();
    }
}