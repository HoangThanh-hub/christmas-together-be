package com.christmastogether.be.security;

import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Dịch vụ tạo và xác thực JWT Access Token chuẩn HS256 (RFC 7519).
 */
@Service
public class JwtService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();

    private final byte[] secretKeyBytes;
    private final long accessTokenExpirationMs;
    private final ObjectMapper objectMapper;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.access-token-expiration-ms:900000}") long accessTokenExpirationMs,
            ObjectMapper objectMapper
    ) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("app.jwt.secret phải có độ dài tối thiểu 32 bytes (256-bit)");
        }
        this.secretKeyBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.accessTokenExpirationMs = accessTokenExpirationMs;
        this.objectMapper = objectMapper;
    }

    public String generateAccessToken(User user) {
        long nowSeconds = Instant.now().getEpochSecond();
        long expSeconds = nowSeconds + Math.max(1L, accessTokenExpirationMs / 1000L);

        Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", String.valueOf(user.getId()));
        claims.put("email", user.getEmail());
        claims.put("role", user.getRole().name());
        claims.put("iat", nowSeconds);
        claims.put("exp", expSeconds);

        String encodedHeader = encodeJson(header);
        String encodedPayload = encodeJson(claims);
        String signingInput = encodedHeader + "." + encodedPayload;
        String signature = sign(signingInput);

        return signingInput + "." + signature;
    }

    public JwtClaims parseAndValidateToken(String token) {
        if (token == null || token.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        String signingInput = parts[0] + "." + parts[1];
        String expectedSig = sign(signingInput);
        byte[] actualSigBytes = parts[2].getBytes(StandardCharsets.UTF_8);
        byte[] expectedSigBytes = expectedSig.getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(actualSigBytes, expectedSigBytes)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        try {
            byte[] payloadBytes = BASE64_URL_DECODER.decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(
                    payloadBytes,
                    new TypeReference<Map<String, Object>>() {}
            );

            Object subObj = claims.get("sub");
            Object emailObj = claims.get("email");
            Object roleObj = claims.get("role");
            Object expObj = claims.get("exp");

            if (subObj == null || emailObj == null || roleObj == null || !(expObj instanceof Number expNum)) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED);
            }

            long expSeconds = expNum.longValue();
            if (Instant.now().getEpochSecond() >= expSeconds) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED, "Access token đã hết hạn");
            }

            Long userId = Long.parseLong(subObj.toString());
            UserRole role = UserRole.valueOf(roleObj.toString());
            return new JwtClaims(userId, emailObj.toString(), role);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }

    public long getAccessTokenExpirationSeconds() {
        return Math.max(1L, accessTokenExpirationMs / 1000L);
    }

    private String encodeJson(Map<String, Object> data) {
        try {
            byte[] jsonBytes = objectMapper.writeValueAsBytes(data);
            return BASE64_URL_ENCODER.encodeToString(jsonBytes);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể mã hóa JWT", ex);
        }
    }

    private String sign(String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretKeyBytes, HMAC_ALGORITHM));
            byte[] signatureBytes = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
            return BASE64_URL_ENCODER.encodeToString(signatureBytes);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Không thể ký JWT", ex);
        }
    }

    public record JwtClaims(Long userId, String email, UserRole role) {
    }
}
