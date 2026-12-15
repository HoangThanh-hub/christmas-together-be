package com.christmastogether.be.security;

import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {

    private static final String TEST_SECRET = "test-only-jwt-secret-key-with-at-least-32-bytes";
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldGenerateAndValidateAccessToken() {
        JwtService jwtService = new JwtService(TEST_SECRET, 900_000, objectMapper);
        User user = createUser(10L, "user@example.com", UserRole.USER);

        String token = jwtService.generateAccessToken(user);
        JwtService.JwtClaims claims = jwtService.parseAndValidateToken(token);

        assertEquals(10L, claims.userId());
        assertEquals("user@example.com", claims.email());
        assertEquals(UserRole.USER, claims.role());
    }

    @Test
    void shouldRejectTamperedTokenSignature() {
        JwtService jwtService = new JwtService(TEST_SECRET, 900_000, objectMapper);
        User user = createUser(10L, "user@example.com", UserRole.USER);

        String token = jwtService.generateAccessToken(user);
        String tampered = token.substring(0, token.length() - 2) + "aa";

        BusinessException ex = assertThrows(BusinessException.class,
                () -> jwtService.parseAndValidateToken(tampered));
        assertEquals(ErrorCode.UNAUTHORIZED, ex.getErrorCode());
    }

    @Test
    void shouldRejectExpiredToken() throws InterruptedException {
        JwtService jwtService = new JwtService(TEST_SECRET, 1_000, objectMapper);
        User user = createUser(10L, "user@example.com", UserRole.USER);

        String token = jwtService.generateAccessToken(user);
        Thread.sleep(1_100);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> jwtService.parseAndValidateToken(token));
        assertEquals(ErrorCode.UNAUTHORIZED, ex.getErrorCode());
    }

    private User createUser(Long id, String email, UserRole role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail(email);
        user.setRole(role);
        return user;
    }
}
