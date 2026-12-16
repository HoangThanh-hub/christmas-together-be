package com.christmastogether.be.service.storage;

import com.christmastogether.be.config.R2Properties;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Service
public class R2StorageService implements ObjectStorageService {

    private static final Logger log = LoggerFactory.getLogger(R2StorageService.class);

    private final R2Properties properties;
    private final ObjectProvider<S3Client> s3ClientProvider;

    public R2StorageService(R2Properties properties, ObjectProvider<S3Client> s3ClientProvider) {
        this.properties = properties;
        this.s3ClientProvider = s3ClientProvider;
    }

    @Override
    public String uploadObject(String storageKey, byte[] content, String contentType) {
        S3Client client = requireClient();
        try {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(properties.getBucket().trim())
                    .key(storageKey)
                    .contentType(contentType)
                    .contentLength((long) content.length)
                    .build();

            client.putObject(request, RequestBody.fromBytes(content));
            return buildPublicUrl(storageKey);
        } catch (SdkException ex) {
            log.error("Upload object lên R2 thất bại cho storageKey={}: {}", storageKey, ex.getMessage());
            throw new BusinessException(ErrorCode.STORAGE_ERROR, "Không thể tải ảnh lên hệ thống lưu trữ");
        }
    }

    @Override
    public void deleteObject(String storageKey) {
        S3Client client = s3ClientProvider.getIfAvailable();
        if (client == null || !properties.isConfigured()) {
            log.warn("Bỏ qua xóa object trên R2 vì chưa cấu hình R2. storageKey={}", storageKey);
            return;
        }
        try {
            deleteOnce(client, storageKey);
        } catch (SdkException ex) {
            log.warn("Xóa bù object trên R2 thất bại. storageKey={}, status=MANUAL_CLEANUP_REQUIRED, reason={}",
                    storageKey, ex.getMessage());
        }
    }

    @Override
    public void deleteObjectWithRetry(String storageKey, int maxAttempts) {
        S3Client client = s3ClientProvider.getIfAvailable();
        if (client == null || !properties.isConfigured()) {
            log.warn("Bỏ qua xóa object trên R2 vì chưa cấu hình R2. storageKey={}, status=MANUAL_CLEANUP_REQUIRED", storageKey);
            return;
        }

        int attempts = Math.max(1, maxAttempts);
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                deleteOnce(client, storageKey);
                return;
            } catch (SdkException ex) {
                log.warn("Xóa object trên R2 thất bại (lần {}/{}). storageKey={}, reason={}",
                        attempt, attempts, storageKey, ex.getMessage());
                if (attempt == attempts) {
                    log.error("Xóa object trên R2 thất bại sau {} lần thử. storageKey={}, status=MANUAL_CLEANUP_REQUIRED",
                            attempts, storageKey);
                }
            }
        }
    }

    private void deleteOnce(S3Client client, String storageKey) {
        DeleteObjectRequest request = DeleteObjectRequest.builder()
                .bucket(properties.getBucket().trim())
                .key(storageKey)
                .build();
        client.deleteObject(request);
    }

    private S3Client requireClient() {
        S3Client client = s3ClientProvider.getIfAvailable();
        if (client == null || !properties.isConfigured()) {
            throw new BusinessException(ErrorCode.STORAGE_NOT_CONFIGURED);
        }
        return client;
    }

    private String buildPublicUrl(String storageKey) {
        String base = properties.getPublicBaseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String normalizedKey = storageKey.startsWith("/") ? storageKey.substring(1) : storageKey;
        return base + "/" + normalizedKey;
    }
}
