package com.christmastogether.be.controller;

import com.christmastogether.be.common.ApiResponse;
import com.christmastogether.be.dto.auth.AuthResponse;
import com.christmastogether.be.dto.auth.GoogleLoginRequest;
import com.christmastogether.be.dto.auth.LoginRequest;
import com.christmastogether.be.dto.auth.RefreshTokenRequest;
import com.christmastogether.be.dto.auth.RegisterRequest;
import com.christmastogether.be.dto.auth.SetPasswordRequest;
import com.christmastogether.be.dto.user.UserResponse;
import com.christmastogether.be.security.UserPrincipal;
import com.christmastogether.be.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Đăng ký, đăng nhập (Email & Google), liên kết Google, làm mới token và đăng xuất")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @Operation(summary = "Đăng ký tài khoản bằng Email và Password")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Đăng ký thành công", response));
    }

    @PostMapping("/login")
    @Operation(summary = "Đăng nhập bằng Email và Password")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.ok("Đăng nhập thành công", response));
    }

    @PostMapping("/google")
    @Operation(summary = "Đăng nhập hoặc đăng ký bằng Google ID Token")
    public ResponseEntity<ApiResponse<AuthResponse>> loginWithGoogle(
            @Valid @RequestBody GoogleLoginRequest request
    ) {
        AuthResponse response = authService.loginWithGoogle(request);
        return ResponseEntity.ok(ApiResponse.ok("Đăng nhập Google thành công", response));
    }

    @PostMapping("/link-google")
    @Operation(summary = "Liên kết tài khoản Google vào tài khoản hiện tại")
    public ResponseEntity<ApiResponse<UserResponse>> linkGoogle(
            @Valid @RequestBody GoogleLoginRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        UserResponse response = authService.linkGoogle(request, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Liên kết tài khoản Google thành công", response));
    }

    @PostMapping("/set-password")
    @Operation(summary = "Thiết lập mật khẩu cho tài khoản chỉ dùng Google")
    public ResponseEntity<ApiResponse<Void>> setPassword(
            @Valid @RequestBody SetPasswordRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        authService.setPassword(request, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Thiết lập mật khẩu thành công", null));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Làm mới Access Token bằng Refresh Token (có rotation)")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        AuthResponse response = authService.refresh(request);
        return ResponseEntity.ok(ApiResponse.ok("Làm mới token thành công", response));
    }

    @PostMapping("/logout")
    @Operation(summary = "Đăng xuất và thu hồi Refresh Token hiện tại")
    public ResponseEntity<ApiResponse<Void>> logout(
            @Valid @RequestBody RefreshTokenRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        authService.logout(request, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Đăng xuất thành công", null));
    }
}
