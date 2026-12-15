package com.christmastogether.be.service;

import com.christmastogether.be.dto.user.UserResponse;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }

        return UserResponse.from(user);
    }
}
