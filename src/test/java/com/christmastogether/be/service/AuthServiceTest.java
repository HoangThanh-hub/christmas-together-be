package com.christmastogether.be.service;

import com.christmastogether.be.dto.auth.AuthResponse;
import com.christmastogether.be.dto.auth.LoginRequest;
import com.christmastogether.be.dto.auth.RefreshTokenRequest;
import com.christmastogether.be.dto.auth.RegisterRequest;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.UserRepository;
import com.christmastogether.be.security.JwtService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        jwtService = new JwtService("test-only-jwt-secret-key-with-at-least-32-bytes", 900_000, new ObjectMapper());
        authService = new AuthService(userRepository, passwordEncoder, jwtService, refreshTokenService);
    }

    @Test
    void registerShouldCreateActiveUserWithHashedPasswordAndTokens() {
        RegisterRequest request = new RegisterRequest("NewUser@Example.com", "StrongPass123", "Thanh");
        when(userRepository.existsByEmailIgnoreCase("newuser@example.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", 1L);
            return u;
        });
        when(refreshTokenService.createRefreshToken(any(User.class))).thenReturn("raw-refresh-token");

        AuthResponse response = authService.register(request);

        assertNotNull(response.accessToken());
        assertEquals("raw-refresh-token", response.refreshToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals("newuser@example.com", response.user().email());
        assertEquals(UserStatus.ACTIVE, response.user().status());
        assertEquals(UserRole.USER, response.user().role());
        assertFalse(response.user().emailVerified());
    }

    @Test
    void registerShouldThrowWhenEmailAlreadyExists() {
        RegisterRequest request = new RegisterRequest("dup@example.com", "StrongPass123", "Thanh");
        when(userRepository.existsByEmailIgnoreCase("dup@example.com")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class, () -> authService.register(request));
        assertEquals(ErrorCode.EMAIL_ALREADY_EXISTS, ex.getErrorCode());
    }

    @Test
    void loginShouldSucceedWithValidCredentials() {
        User user = createUser(5L, "user@example.com", "StrongPass123", UserStatus.ACTIVE);
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(refreshTokenService.createRefreshToken(user)).thenReturn("refresh-xyz");

        AuthResponse response = authService.login(new LoginRequest("user@example.com", "StrongPass123"));

        assertNotNull(response.accessToken());
        assertEquals("refresh-xyz", response.refreshToken());
        assertEquals(5L, response.user().id());
    }

    @Test
    void loginShouldFailWhenPasswordIsWrong() {
        User user = createUser(5L, "user@example.com", "StrongPass123", UserStatus.ACTIVE);
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("user@example.com", "WrongPass")));
        assertEquals(ErrorCode.INVALID_CREDENTIALS, ex.getErrorCode());
    }

    @Test
    void loginShouldFailWhenAccountIsLockedOrDisabled() {
        User locked = createUser(5L, "locked@example.com", "StrongPass123", UserStatus.LOCKED);
        when(userRepository.findByEmailIgnoreCase("locked@example.com")).thenReturn(Optional.of(locked));

        BusinessException lockedEx = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("locked@example.com", "StrongPass123")));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, lockedEx.getErrorCode());

        User disabled = createUser(6L, "disabled@example.com", "StrongPass123", UserStatus.DISABLED);
        when(userRepository.findByEmailIgnoreCase("disabled@example.com")).thenReturn(Optional.of(disabled));

        BusinessException disabledEx = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("disabled@example.com", "StrongPass123")));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, disabledEx.getErrorCode());
    }

    @Test
    void refreshShouldReturnRotatedTokens() {
        User user = createUser(7L, "user@example.com", "StrongPass123", UserStatus.ACTIVE);
        when(refreshTokenService.rotateRefreshToken("old-token"))
                .thenReturn(new RefreshTokenService.RotatedTokenResult(user, "new-token"));

        AuthResponse response = authService.refresh(new RefreshTokenRequest("old-token"));

        assertTrue(response.accessToken().split("\\.").length == 3);
        assertEquals("new-token", response.refreshToken());
        assertEquals(7L, response.user().id());
    }

    @Test
    void logoutShouldRevokeRefreshToken() {
        authService.logout(new RefreshTokenRequest("token-to-revoke"), 9L);
        verify(refreshTokenService).revokeRefreshToken("token-to-revoke", 9L);
    }

    private User createUser(Long id, String email, String rawPassword, UserStatus status) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setDisplayName("User");
        user.setStatus(status);
        user.setRole(UserRole.USER);
        return user;
    }
}
