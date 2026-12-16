package com.christmastogether.be.config;

import java.net.URI;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

@Configuration
@EnableConfigurationProperties(R2Properties.class)
public class R2Config {

    @Bean
    @ConditionalOnProperty(prefix = "app.r2", name = "enabled", havingValue = "true")
    public S3Client r2S3Client(R2Properties properties) {
        if (!properties.isConfigured()) {
            throw new IllegalStateException("R2 đã được bật nhưng thiếu cấu hình endpoint, bucket, credentials hoặc publicBaseUrl");
        }
        return S3Client.builder()
                .endpointOverride(URI.create(properties.getEndpoint().trim()))
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(
                                properties.getAccessKeyId().trim(),
                                properties.getSecretAccessKey().trim()
                        )
                ))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build())
                .build();
    }
}
