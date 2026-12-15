package com.christmastogether.be.controller;

import com.christmastogether.be.common.ApiResponse;
import com.christmastogether.be.dto.HealthResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint công khai để kiểm tra trạng thái hoạt động của Backend.
 */
@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "Health", description = "Kiểm tra trạng thái hoạt động của hệ thống")
public class HealthController {

    @GetMapping
    @Operation(summary = "Kiểm tra sức khỏe Backend")
    public ResponseEntity<ApiResponse<HealthResponse>> checkHealth() {
        HealthResponse health = new HealthResponse("UP", "christmas-together-be", Instant.now());
        return ResponseEntity.ok(ApiResponse.ok("Backend is running", health));
    }
}
