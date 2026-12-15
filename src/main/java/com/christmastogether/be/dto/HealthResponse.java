package com.christmastogether.be.dto;

import java.time.Instant;

/**
 * Dữ liệu trả về cho endpoint kiểm tra sức khỏe hệ thống.
 */
public record HealthResponse(
        String status,
        String service,
        Instant timestamp
) {
}
