package com.christmastogether.be.security;

import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GoogleTokenVerifierTest {

    private static final String CLIENT_ID = "test-client.apps.googleusercontent.com";

    @Mock
    private JwtDecoder jwtDecoder;

    private GoogleTokenVerifier verifier;

    @BeforeEach
    void setUp() {
        verifier = new GoogleTokenVerifier(CLIENT_ID, jwtDecoder);
    }

    @Test
    void verifyShouldSucceedWhenTokenIsValid() {
        Jwt jwt = buildJwt(
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                Instant.now().plusSeconds(300),
                "google-sub-123",
                "Alice@Example.com",
                true
        );
        when(jwtDecoder.decode("valid-id-token")).thenReturn(jwt);

        GoogleTokenVerifier.GoogleUserInfo info = verifier.verify("valid-id-token");

        assertEquals("google-sub-123", info.googleId());
        assertEquals("alice@example.com", info.email());
        assertEquals("Alice", info.displayName());
        assertEquals("https://example.com/avatar.png", info.avatarUrl());
    }

    @Test
    void verifyShouldRejectInvalidSignatureOrMalformedToken() {
        when(jwtDecoder.decode("bad-token")).thenThrow(new JwtException("Invalid signature"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> verifier.verify("bad-token"));
        assertEquals(ErrorCode.INVALID_GOOGLE_TOKEN, ex.getErrorCode());
    }

    @Test
    void verifyShouldRejectExpiredToken() {
        Jwt jwt = buildJwt(
                "accounts.google.com",
                List.of(CLIENT_ID),
                Instant.now().minusSeconds(10),
                "google-sub-123",
                "alice@example.com",
                true
        );
        when(jwtDecoder.decode("expired-token")).thenReturn(jwt);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> verifier.verify("expired-token"));
        assertEquals(ErrorCode.INVALID_GOOGLE_TOKEN, ex.getErrorCode());
    }

    @Test
    void verifyShouldRejectWrongAudience() {
        Jwt jwt = buildJwt(
                "https://accounts.google.com",
                List.of("other-client.apps.googleusercontent.com"),
                Instant.now().plusSeconds(300),
                "google-sub-123",
                "alice@example.com",
                true
        );
        when(jwtDecoder.decode("wrong-aud-token")).thenReturn(jwt);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> verifier.verify("wrong-aud-token"));
        assertEquals(ErrorCode.INVALID_GOOGLE_TOKEN, ex.getErrorCode());
    }

    @Test
    void verifyShouldRejectUnverifiedEmail() {
        Jwt jwt = buildJwt(
                "https://accounts.google.com",
                List.of(CLIENT_ID),
                Instant.now().plusSeconds(300),
                "google-sub-123",
                "alice@example.com",
                false
        );
        when(jwtDecoder.decode("unverified-email-token")).thenReturn(jwt);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> verifier.verify("unverified-email-token"));
        assertEquals(ErrorCode.INVALID_GOOGLE_TOKEN, ex.getErrorCode());
    }

    private Jwt buildJwt(
            String issuer,
            List<String> audience,
            Instant expiresAt,
            String subject,
            String email,
            boolean emailVerified
    ) {
        return new Jwt(
                "mock-token",
                Instant.now().minusSeconds(60),
                expiresAt,
                Map.of("alg", "RS256", "kid", "key-1"),
                Map.of(
                        "iss", issuer,
                        "aud", audience,
                        "sub", subject,
                        "email", email,
                        "email_verified", emailVerified,
                        "name", "Alice",
                        "picture", "https://example.com/avatar.png"
                )
        );
    }
}
