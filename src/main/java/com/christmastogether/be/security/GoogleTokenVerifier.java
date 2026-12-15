package com.christmastogether.be.security;

import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Xác minh Google ID Token bằng NimbusJwtDecoder (chỉ chấp nhận RS256 và Google JWK Public Keys).
 */
@Component
public class GoogleTokenVerifier {

    private static final String GOOGLE_JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";
    private static final Set<String> VALID_ISSUERS = Set.of(
            "https://accounts.google.com",
            "accounts.google.com"
    );

    private final String googleClientId;
    private final JwtDecoder jwtDecoder;

    @Autowired
    public GoogleTokenVerifier(@Value("${app.google.client-id:}") String googleClientId) {
        this(
                googleClientId,
                NimbusJwtDecoder.withJwkSetUri(GOOGLE_JWK_SET_URI)
                        .jwsAlgorithm(SignatureAlgorithm.RS256)
                        .build()
        );
    }

    GoogleTokenVerifier(String googleClientId, JwtDecoder jwtDecoder) {
        this.googleClientId = googleClientId != null ? googleClientId.trim() : "";
        this.jwtDecoder = jwtDecoder;
    }

    public GoogleUserInfo verify(String idToken) {
        if (googleClientId.isEmpty()) {
            throw new BusinessException(ErrorCode.GOOGLE_AUTH_NOT_CONFIGURED);
        }
        if (idToken == null || idToken.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_GOOGLE_TOKEN);
        }

        Jwt jwt;
        try {
            jwt = jwtDecoder.decode(idToken);
        } catch (JwtException ex) {
            throw new BusinessException(ErrorCode.INVALID_GOOGLE_TOKEN);
        }

        Instant expiresAt = jwt.getExpiresAt();
        if (expiresAt == null || !expiresAt.isAfter(Instant.now())) {
            throw new BusinessException(ErrorCode.INVALID_GOOGLE_TOKEN, "Google ID Token đã hết hạn");
        }

        String issuer = jwt.getIssuer() != null ? jwt.getIssuer().toString() : jwt.getClaimAsString("iss");
        if (issuer == null || !VALID_ISSUERS.contains(issuer)) {
            throw new BusinessException(ErrorCode.INVALID_GOOGLE_TOKEN, "Issuer của Google ID Token không hợp lệ");
        }

        List<String> audience = jwt.getAudience();
        if (audience == null || !audience.contains(googleClientId)) {
            throw new BusinessException(ErrorCode.INVALID_GOOGLE_TOKEN, "Audience của Google ID Token không khớp");
        }

        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_GOOGLE_TOKEN);
        }

        String email = jwt.getClaimAsString("email");
        Boolean emailVerified = jwt.getClaim("email_verified");
        if (email == null || email.isBlank() || !Boolean.TRUE.equals(emailVerified)) {
            throw new BusinessException(ErrorCode.INVALID_GOOGLE_TOKEN, "Email Google chưa được xác minh");
        }

        String normalizedEmail = email.trim().toLowerCase();
        String name = jwt.getClaimAsString("name");
        String displayName = (name != null && !name.isBlank())
                ? name.trim()
                : normalizedEmail.substring(0, normalizedEmail.indexOf('@'));
        String picture = jwt.getClaimAsString("picture");

        return new GoogleUserInfo(subject, normalizedEmail, displayName, picture);
    }

    public record GoogleUserInfo(
            String googleId,
            String email,
            String displayName,
            String avatarUrl
    ) {
    }
}
