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
import static org.junit.jupiter.api.Assertions.assertNull;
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

    @Mock
    private GoogleTokenVerifier googleTokenVerifier;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        jwtService = new JwtService("test-only-jwt-secret-key-with-at-least-32-bytes", 900_000, new ObjectMapper());
        authService = new AuthService(
                userRepository, passwordEncoder, jwtService, refreshTokenService, googleTokenVerifier
        );
    }

    @Test
    void registerShouldCreateActiveUserWithHashedPasswordAndTokens() {
        RegisterRequest request = new RegisterRequest("NewUser@Example.com", "StrongPass123", "Thanh");
        when(userRepository.existsByEmailIgnoreCase("newuser@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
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

    @Test
    void loginWithGoogleShouldCreateNewUserWhenNotExisting() {
        GoogleTokenVerifier.GoogleUserInfo googleUser = new GoogleTokenVerifier.GoogleUserInfo(
                "google-sub-1", "google@example.com", "Google User", "https://pic.url"
        );
        when(googleTokenVerifier.verify("id-token")).thenReturn(googleUser);
        when(userRepository.findByGoogleId("google-sub-1")).thenReturn(Optional.empty());
        when(userRepository.existsByEmailIgnoreCase("google@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", 20L);
            assertNull(u.getPasswordHash());
            assertTrue(u.isEmailVerified());
            return u;
        });
        when(refreshTokenService.createRefreshToken(any(User.class))).thenReturn("refresh-g");

        AuthResponse response = authService.loginWithGoogle(new GoogleLoginRequest("id-token"));

        assertEquals(20L, response.user().id());
        assertEquals("google@example.com", response.user().email());
        assertTrue(response.user().emailVerified());
        assertEquals("refresh-g", response.refreshToken());
    }

    @Test
    void loginWithGoogleShouldLoginExistingLinkedUser() {
        User existing = createUser(21L, "linked@example.com", "Pass1234", UserStatus.ACTIVE);
        existing.setGoogleId("google-sub-2");
        when(googleTokenVerifier.verify("id-token")).thenReturn(
                new GoogleTokenVerifier.GoogleUserInfo("google-sub-2", "linked@example.com", "Linked", null)
        );
        when(userRepository.findByGoogleId("google-sub-2")).thenReturn(Optional.of(existing));
        when(refreshTokenService.createRefreshToken(existing)).thenReturn("refresh-linked");

        AuthResponse response = authService.loginWithGoogle(new GoogleLoginRequest("id-token"));

        assertEquals(21L, response.user().id());
        assertEquals("refresh-linked", response.refreshToken());
    }

    @Test
    void loginWithGoogleShouldRejectDuplicateEmailNotLinked() {
        when(googleTokenVerifier.verify("id-token")).thenReturn(
                new GoogleTokenVerifier.GoogleUserInfo("google-sub-3", "existing@example.com", "User", null)
        );
        when(userRepository.findByGoogleId("google-sub-3")).thenReturn(Optional.empty());
        when(userRepository.existsByEmailIgnoreCase("existing@example.com")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginWithGoogle(new GoogleLoginRequest("id-token")));
        assertEquals(ErrorCode.EMAIL_ALREADY_REGISTERED, ex.getErrorCode());
    }

    @Test
    void loginWithGoogleShouldRejectLockedOrDisabledUser() {
        User locked = createUser(22L, "locked@example.com", "Pass1234", UserStatus.LOCKED);
        locked.setGoogleId("google-locked");
        when(googleTokenVerifier.verify("id-token")).thenReturn(
                new GoogleTokenVerifier.GoogleUserInfo("google-locked", "locked@example.com", "Locked", null)
        );
        when(userRepository.findByGoogleId("google-locked")).thenReturn(Optional.of(locked));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginWithGoogle(new GoogleLoginRequest("id-token")));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, ex.getErrorCode());
    }

    @Test
    void linkGoogleShouldLinkAccountWithoutChangingPasswordHash() {
        User user = createUser(30L, "local@example.com", "OriginalPass123", UserStatus.ACTIVE);
        String originalHash = user.getPasswordHash();

        when(userRepository.findById(30L)).thenReturn(Optional.of(user));
        when(googleTokenVerifier.verify("id-token")).thenReturn(
                new GoogleTokenVerifier.GoogleUserInfo("google-new-sub", "other@gmail.com", "Local", "https://pic")
        );
        when(userRepository.findByGoogleId("google-new-sub")).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        UserResponse response = authService.linkGoogle(new GoogleLoginRequest("id-token"), 30L);

        assertEquals(30L, response.id());
        assertEquals("google-new-sub", user.getGoogleId());
        assertNotNull(user.getGoogleLinkedAt());
        assertEquals(originalHash, user.getPasswordHash());
    }

    @Test
    void linkGoogleShouldThrowConflictWhenGoogleIdBelongsToAnotherUser() {
        User currentUser = createUser(30L, "local@example.com", "Pass1234", UserStatus.ACTIVE);
        User otherUser = createUser(31L, "other@example.com", "Pass1234", UserStatus.ACTIVE);
        otherUser.setGoogleId("google-taken");

        when(userRepository.findById(30L)).thenReturn(Optional.of(currentUser));
        when(googleTokenVerifier.verify("id-token")).thenReturn(
                new GoogleTokenVerifier.GoogleUserInfo("google-taken", "other@gmail.com", "Other", null)
        );
        when(userRepository.findByGoogleId("google-taken")).thenReturn(Optional.of(otherUser));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.linkGoogle(new GoogleLoginRequest("id-token"), 30L));
        assertEquals(ErrorCode.GOOGLE_ACCOUNT_ALREADY_LINKED, ex.getErrorCode());
    }

    @Test
    void setPasswordShouldSucceedForGoogleOnlyUserAndFailIfPasswordAlreadySet() {
        User googleOnly = createUser(40L, "g@example.com", "TempPass", UserStatus.ACTIVE);
        googleOnly.setPasswordHash(null);
        when(userRepository.findById(40L)).thenReturn(Optional.of(googleOnly));

        authService.setPassword(new SetPasswordRequest("NewStrongPass123"), 40L);

        assertNotNull(googleOnly.getPasswordHash());
        assertTrue(passwordEncoder.matches("NewStrongPass123", googleOnly.getPasswordHash()));
        verify(userRepository).save(googleOnly);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.setPassword(new SetPasswordRequest("AnotherPass123"), 40L));
        assertEquals(ErrorCode.PASSWORD_ALREADY_SET, ex.getErrorCode());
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
