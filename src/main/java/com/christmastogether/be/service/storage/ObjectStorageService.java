package com.christmastogether.be.service.storage;

public interface ObjectStorageService {

    /**
     * Tải dữ liệu ảnh lên Object Storage và trả về public URL hiển thị lâu dài.
     */
    String uploadObject(String storageKey, byte[] content, String contentType);

    /**
     * Xóa object trên Object Storage (best-effort khi bù trừ rollback).
     */
    void deleteObject(String storageKey);

    /**
     * Xóa object kèm retry sau khi DB commit; nếu vẫn thất bại phải log rõ để dọn thủ công.
     */
    void deleteObjectWithRetry(String storageKey, int maxAttempts);
}
