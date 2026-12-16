package com.christmastogether.be.security;

import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.repository.UserRepository;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Xác thực JWT ở STOMP CONNECT và kiểm soát quyền SUBSCRIBE/SEND trên kênh WebSocket.
 * Không đưa JWT vào URL query parameter.
 */
@Component
public class WebSocketAuthChannelInterceptor implements ChannelInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ALLOWED_TOPIC = "/topic/tree";

    private final JwtService jwtService;
    private final UserRepository userRepository;

    public WebSocketAuthChannelInterceptor(JwtService jwtService, UserRepository userRepository) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command) || StompCommand.STOMP.equals(command)) {
            authenticateConnect(accessor);
        } else if (StompCommand.SUBSCRIBE.equals(command)) {
            authorizeSubscribe(accessor);
        } else if (StompCommand.SEND.equals(command)) {
            throw new MessageDeliveryException("Không cho phép client gửi message thay đổi dữ liệu qua WebSocket");
        }

        return message;
    }

    private void authenticateConnect(StompHeaderAccessor accessor) {
        String authHeader = accessor.getFirstNativeHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null) {
            authHeader = accessor.getFirstNativeHeader("authorization");
        }

        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            throw new MessageDeliveryException("Thiếu JWT Bearer token khi kết nối WebSocket");
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new MessageDeliveryException("JWT token không hợp lệ");
        }

        try {
            JwtService.JwtClaims claims = jwtService.parseAndValidateToken(token);
            User user = userRepository.findById(claims.userId())
                    .orElseThrow(() -> new MessageDeliveryException("Tài khoản không tồn tại"));
            if (user.getStatus() != UserStatus.ACTIVE) {
                throw new MessageDeliveryException("Tài khoản đang bị khóa hoặc vô hiệu hóa");
            }

            UserPrincipal principal = new UserPrincipal(user.getId(), user.getEmail(), user.getRole());
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
            accessor.setUser(authentication);
        } catch (BusinessException ex) {
            throw new MessageDeliveryException("JWT không hợp lệ hoặc đã hết hạn");
        }
    }

    private void authorizeSubscribe(StompHeaderAccessor accessor) {
        if (accessor.getUser() == null) {
            throw new MessageDeliveryException("Chưa xác thực người dùng khi subscribe");
        }
        if (!ALLOWED_TOPIC.equals(accessor.getDestination())) {
            throw new MessageDeliveryException("Không được phép subscribe topic này");
        }
    }
}
