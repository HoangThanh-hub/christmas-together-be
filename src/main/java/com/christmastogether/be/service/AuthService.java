package com.christmastogether.be.service;

import com.christmastogether.be.dto.auth.AuthResponse;
import com.christmastogether.be.dto.auth.GoogleLoginRequest;
import com.christmastogether.be.dto.auth.LoginRequest;
import com.christmastogether.be.dto.auth.RefreshTokenRequest;
import com.christmastogether.be.dto.auth.RegisterRequest;
import com.christmastogether.be.dto.auth.SetPasswordRequest;
import com.christmastogether.be.dto.user.UserResponse;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.UserRepository;
import com.christmastogether.be.security.GoogleTokenVerifier;
import com.christmastogether.be.security.JwtService;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xử lý nghiệp vụ đăng ký, đăng nhập (Email/Password & Google),
 * liên kết Google, thiết lập mật khẩu, làm mới token và đăng xuất.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final GoogleTokenVerifier googleTokenVerifier;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            GoogleTokenVerifier googleTokenVerifier
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.googleTokenVerifier = googleTokenVerifier;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName().trim());
        user.setStatus(UserStatus.ACTIVE);
        user.setRole(UserRole.USER);
        user.setEmailVerified(false);

        try {
            User savedUser = userRepository.saveAndFlush(user);
            return issueTokens(savedUser);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }

        return issueTokens(user);
    }

    @Transactional
    public AuthResponse loginWithGoogle(GoogleLoginRequest request) {
        GoogleTokenVerifier.GoogleUserInfo googleUser = googleTokenVerifier.verify(request.idToken());

        // Trường hợp A: google_id đã tồn tại
        Optional<User> existingByGoogleId = userRepository.findByGoogleId(googleUser.googleId());
        if (existingByGoogleId.isPresent()) {
            User user = existingByGoogleId.get();
            if (user.getStatus() != UserStatus.ACTIVE) {
                throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
            }
            return issueTokens(user);
        }

        // Trường hợp C: google_id chưa có nhưng email đã tồn tại -> không tự động liên kết
        if (userRepository.existsByEmailIgnoreCase(googleUser.email())) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }

        // Trường hợp B: tạo mới tài khoản từ thông tin Google đã xác minh
        User newUser = new User();
        newUser.setEmail(googleUser.email());
        newUser.setGoogleId(googleUser.googleId());
        newUser.setGoogleLinkedAt(Instant.now());
        newUser.setDisplayName(googleUser.displayName());
        newUser.setAvatarUrl(googleUser.avatarUrl());
        newUser.setEmailVerified(true);
        newUser.setPasswordHash(null);
        newUser.setStatus(UserStatus.ACTIVE);
        newUser.setRole(UserRole.USER);

        try {
            User savedUser = userRepository.saveAndFlush(newUser);
            return issueTokens(savedUser);
        } catch (DataIntegrityViolationException ex) {
            // Xử lý race condition nếu hai request đăng nhập Google cùng lúc
            Optional<User> concurrentGoogleUser = userRepository.findByGoogleId(googleUser.googleId());
            if (concurrentGoogleUser.isPresent()) {
                User user = concurrentGoogleUser.get();
                if (user.getStatus() != UserStatus.ACTIVE) {
                    throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
                }
                return issueTokens(user);
            }
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
    }

    @Transactional
    public UserResponse linkGoogle(GoogleLoginRequest request, Long currentUserId) {
        User currentUser = userRepository.findById(currentUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));

        if (currentUser.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }

        GoogleTokenVerifier.GoogleUserInfo googleUser = googleTokenVerifier.verify(request.idToken());

        if (currentUser.getGoogleId() != null) {
            if (currentUser.getGoogleId().equals(googleUser.googleId())) {
                return UserResponse.from(currentUser);
            }
            throw new BusinessException(
                    ErrorCode.GOOGLE_ACCOUNT_ALREADY_LINKED,
                    "Tài khoản của bạn đã liên kết với một tài khoản Google khác"
            );
        }

        Optional<User> otherOwner = userRepository.findByGoogleId(googleUser.googleId());
        if (otherOwner.isPresent() && !otherOwner.get().getId().equals(currentUserId)) {
            throw new BusinessException(ErrorCode.GOOGLE_ACCOUNT_ALREADY_LINKED);
        }

        currentUser.setGoogleId(googleUser.googleId());
        currentUser.setGoogleLinkedAt(Instant.now());
        if (currentUser.getAvatarUrl() == null && googleUser.avatarUrl() != null) {
            currentUser.setAvatarUrl(googleUser.avatarUrl());
        }

        try {
            User saved = userRepository.saveAndFlush(currentUser);
            return UserResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(ErrorCode.GOOGLE_ACCOUNT_ALREADY_LINKED);
        }
    }

    @Transactional
    public void setPassword(SetPasswordRequest request, Long currentUserId) {
        User currentUser = userRepository.findById(currentUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));

        if (currentUser.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }

        if (currentUser.getPasswordHash() != null) {
            throw new BusinessException(ErrorCode.PASSWORD_ALREADY_SET);
        }

        currentUser.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(currentUser);
    }

    @Transactional
    public AuthResponse refresh(RefreshTokenRequest request) {
        RefreshTokenService.RotatedTokenResult rotated =
                refreshTokenService.rotateRefreshToken(request.refreshToken());

        String accessToken = jwtService.generateAccessToken(rotated.user());
        return AuthResponse.of(
                accessToken,
                rotated.newRefreshToken(),
                jwtService.getAccessTokenExpirationSeconds(),
                UserResponse.from(rotated.user())
        );
    }

    @Transactional
    public void logout(RefreshTokenRequest request, Long currentUserId) {
        refreshTokenService.revokeRefreshToken(request.refreshToken(), currentUserId);
    }

    private AuthResponse issueTokens(User user) {
        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.createRefreshToken(user);
        return AuthResponse.of(
                accessToken,
                refreshToken,
                jwtService.getAccessTokenExpirationSeconds(),
                UserResponse.from(user)
        );
    }
}
