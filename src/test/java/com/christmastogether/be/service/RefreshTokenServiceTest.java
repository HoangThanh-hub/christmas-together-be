package com.christmastogether.be.service;

import com.christmastogether.be.entity.RefreshToken;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.RefreshTokenRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private RefreshTokenService refreshTokenService;

    @BeforeEach
    void setUp() {
        refreshTokenService = new RefreshTokenService(refreshTokenRepository, 604_800_000L);
    }

    @Test
    void createRefreshTokenShouldStoreSha256HashNotPlaintext() {
        User user = createActiveUser(1L);
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        String rawToken = refreshTokenService.createRefreshToken(user);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());

        RefreshToken saved = captor.getValue();
        assertNotNull(rawToken);
        assertNotEquals(rawToken, saved.getTokenHash());
        assertEquals(64, saved.getTokenHash().length());
    }

    @Test
    void rotateRefreshTokenShouldRevokeOldAndIssueNewToken() {
        User user = createActiveUser(1L);
        String oldRawToken = "sample-old-refresh-token";
        RefreshToken existing = new RefreshToken();
        existing.setUser(user);
        existing.setTokenHash(RefreshTokenService.hashToken(oldRawToken));
        existing.setExpiresAt(Instant.now().plusSeconds(3600));
        existing.setRevoked(false);

        when(refreshTokenRepository.findByTokenHashForUpdate(existing.getTokenHash()))
                .thenReturn(Optional.of(existing));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshTokenService.RotatedTokenResult result = refreshTokenService.rotateRefreshToken(oldRawToken);

        assertTrue(existing.isRevoked());
        assertNotEquals(oldRawToken, result.newRefreshToken());
        assertEquals(1L, result.user().getId());
        verify(refreshTokenRepository, times(2)).save(any(RefreshToken.class));
    }

    @Test
    void rotateRefreshTokenShouldRejectRevokedToken() {
        User user = createActiveUser(1L);
        String oldRawToken = "revoked-token";
        RefreshToken existing = new RefreshToken();
        existing.setUser(user);
        existing.setTokenHash(RefreshTokenService.hashToken(oldRawToken));
        existing.setExpiresAt(Instant.now().plusSeconds(3600));
        existing.setRevoked(true);

        when(refreshTokenRepository.findByTokenHashForUpdate(existing.getTokenHash()))
                .thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> refreshTokenService.rotateRefreshToken(oldRawToken));
        assertEquals(ErrorCode.INVALID_REFRESH_TOKEN, ex.getErrorCode());
    }

    @Test
    void rotateRefreshTokenShouldRejectExpiredToken() {
        User user = createActiveUser(1L);
        String oldRawToken = "expired-token";
        RefreshToken existing = new RefreshToken();
        existing.setUser(user);
        existing.setTokenHash(RefreshTokenService.hashToken(oldRawToken));
        existing.setExpiresAt(Instant.now().minusSeconds(60));
        existing.setRevoked(false);

        when(refreshTokenRepository.findByTokenHashForUpdate(existing.getTokenHash()))
                .thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> refreshTokenService.rotateRefreshToken(oldRawToken));
        assertEquals(ErrorCode.INVALID_REFRESH_TOKEN, ex.getErrorCode());
    }

    @Test
    void revokeRefreshTokenShouldMarkRevokedWithoutDeletingRecord() {
        User user = createActiveUser(1L);
        String rawToken = "active-token";
        RefreshToken existing = new RefreshToken();
        existing.setUser(user);
        existing.setTokenHash(RefreshTokenService.hashToken(rawToken));
        existing.setExpiresAt(Instant.now().plusSeconds(3600));
        existing.setRevoked(false);

        when(refreshTokenRepository.findByTokenHashForUpdate(existing.getTokenHash()))
                .thenReturn(Optional.of(existing));

        refreshTokenService.revokeRefreshToken(rawToken, 1L);

        assertTrue(existing.isRevoked());
        verify(refreshTokenRepository).save(existing);
        verify(refreshTokenRepository, never()).delete(any());
    }

    @Test
    void revokeRefreshTokenShouldThrowForbiddenWhenTokenBelongsToAnotherUser() {
        User userB = createActiveUser(2L);
        String userBToken = "user-b-active-token";
        RefreshToken existing = new RefreshToken();
        existing.setUser(userB);
        existing.setTokenHash(RefreshTokenService.hashToken(userBToken));
        existing.setExpiresAt(Instant.now().plusSeconds(3600));
        existing.setRevoked(false);

        when(refreshTokenRepository.findByTokenHashForUpdate(existing.getTokenHash()))
                .thenReturn(Optional.of(existing));

        Long userAId = 1L;
        BusinessException ex = assertThrows(BusinessException.class,
                () -> refreshTokenService.revokeRefreshToken(userBToken, userAId));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        assertFalse(existing.isRevoked());
        verify(refreshTokenRepository).findByTokenHashForUpdate(existing.getTokenHash());
        verify(refreshTokenRepository, never()).save(any());
        verify(refreshTokenRepository, never()).delete(any());
        verifyNoMoreInteractions(refreshTokenRepository);
    }

    private User createActiveUser(Long id) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail("user@example.com");
        user.setStatus(UserStatus.ACTIVE);
        return user;
    }
}
