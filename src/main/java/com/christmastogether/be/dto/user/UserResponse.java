package com.christmastogether.be.dto.user;

import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import java.time.Instant;

/**
 * Thông tin người dùng trả về cho client (tuyệt đối không chứa passwordHash hay dữ liệu nhạy cảm).
 */
public record UserResponse(
        Long id,
        String email,
        String displayName,
        String avatarUrl,
        boolean emailVerified,
        UserStatus status,
        UserRole role,
        Instant createdAt
) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getAvatarUrl(),
                user.isEmailVerified(),
                user.getStatus(),
                user.getRole(),
                user.getCreatedAt()
        );
    }
}
