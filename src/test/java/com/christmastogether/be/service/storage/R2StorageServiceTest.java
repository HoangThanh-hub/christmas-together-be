package com.christmastogether.be.service.storage;

import com.christmastogether.be.config.R2Properties;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class R2StorageServiceTest {

    @Mock
    private S3Client s3Client;

    @Mock
    private ObjectProvider<S3Client> s3ClientProvider;

    private R2Properties properties;
    private R2StorageService r2StorageService;

    @BeforeEach
    void setUp() {
        properties = new R2Properties();
        properties.setEnabled(true);
        properties.setEndpoint("https://account.r2.cloudflarestorage.com");
        properties.setBucket("christmas-photos");
        properties.setAccessKeyId("test-key");
        properties.setSecretAccessKey("test-secret");
        properties.setPublicBaseUrl("https://cdn.example.com/");

        r2StorageService = new R2StorageService(properties, s3ClientProvider);
    }

    @Test
    void uploadObjectShouldReturnPublicUrl() {
        when(s3ClientProvider.getIfAvailable()).thenReturn(s3Client);
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        String url = r2StorageService.uploadObject("photos/garland/2026/12/abc.webp", new byte[] {1, 2, 3}, "image/webp");

        assertEquals("https://cdn.example.com/photos/garland/2026/12/abc.webp", url);
        verify(s3Client).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    void uploadObjectShouldThrowStorageErrorWhenR2Fails() {
        when(s3ClientProvider.getIfAvailable()).thenReturn(s3Client);
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(SdkClientException.create("Connection refused"));

        BusinessException ex = assertThrows(BusinessException.class, () ->
                r2StorageService.uploadObject("photos/garland/abc.jpg", new byte[] {1, 2}, "image/jpeg"));

        assertEquals(ErrorCode.STORAGE_ERROR, ex.getErrorCode());
    }

    @Test
    void uploadObjectShouldThrowNotConfiguredWhenDisabled() {
        properties.setEnabled(false);
        when(s3ClientProvider.getIfAvailable()).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                r2StorageService.uploadObject("photos/garland/abc.jpg", new byte[] {1, 2}, "image/jpeg"));

        assertEquals(ErrorCode.STORAGE_NOT_CONFIGURED, ex.getErrorCode());
    }

    @Test
    void deleteObjectWithRetryShouldRetryUpToMaxAttemptsWithoutThrowing() {
        when(s3ClientProvider.getIfAvailable()).thenReturn(s3Client);
        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenThrow(SdkClientException.create("R2 temporary error"));

        assertDoesNotThrow(() -> r2StorageService.deleteObjectWithRetry("photos/garland/abc.jpg", 3));
        verify(s3Client, times(3)).deleteObject(any(DeleteObjectRequest.class));
    }
}
