package com.christmastogether.be.security;

import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WebSocketAuthChannelInterceptorTest {

    private static final String TEST_SECRET = "this-is-a-very-strong-test-secret-key-at-least-32-bytes";

    private JwtService jwtService;
    private UserRepository userRepository;
    private WebSocketAuthChannelInterceptor interceptor;
    private MessageChannel dummyChannel;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(TEST_SECRET, 900_000L, new ObjectMapper());
        userRepository = mock(UserRepository.class);
        interceptor = new WebSocketAuthChannelInterceptor(jwtService, userRepository);
        dummyChannel = mock(MessageChannel.class);
    }

    @Test
    void connectWithoutJwtShouldBeRejected() {
        Message<byte[]> msg = createStompMessage(StompCommand.CONNECT, null, null, null);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(msg, dummyChannel));
    }

    @Test
    void connectWithExpiredJwtShouldBeRejected() {
        JwtService expiredJwtService = new JwtService(TEST_SECRET, 1_000L, new ObjectMapper());
        // Tạo token hết hạn bằng cách đặt expiration âm qua token giả mạo chữ ký hợp lệ? Dùng secret khác hoặc token cũ:
        // Tạo token với JwtService bình thường rồi chỉnh sửa payload sẽ fail signature -> test bằng expired token thực:
        String expiredToken = createExpiredToken();
        Message<byte[]> msg = createStompMessage(StompCommand.CONNECT, "Bearer " + expiredToken, null, null);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(msg, dummyChannel));
    }

    @Test
    void connectWithValidJwtShouldAuthenticateUser() {
        User active = createUser(42L, "thanh@example.com", UserStatus.ACTIVE);
        when(userRepository.findById(42L)).thenReturn(Optional.of(active));

        String token = createValidToken(42L, "thanh@example.com");
        Message<byte[]> msg = createStompMessage(StompCommand.CONNECT, "Bearer " + token, null, null);

        Message<?> result = interceptor.preSend(msg, dummyChannel);
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(result);

        assertNotNull(accessor.getUser());
        assertEquals("thanh@example.com", accessor.getUser().getName());
    }

    @Test
    void connectOrStompWithLockedOrDisabledUserShouldBeRejected() {
        User locked = createUser(43L, "locked@example.com", UserStatus.LOCKED);
        when(userRepository.findById(43L)).thenReturn(Optional.of(locked));
        String token = createValidToken(43L, "locked@example.com");

        Message<byte[]> connectMsg = createStompMessage(StompCommand.CONNECT, "Bearer " + token, null, null);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(connectMsg, dummyChannel));

        Message<byte[]> stompFrameNoToken = createStompMessage(StompCommand.STOMP, null, null, null);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(stompFrameNoToken, dummyChannel));
    }

    @Test
    void subscribeShouldRequireAuthenticationAndAllowedTopicOnly() {
        Message<byte[]> unauthSub = createStompMessage(StompCommand.SUBSCRIBE, null, "/topic/tree", null);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(unauthSub, dummyChannel));

        UserPrincipal principal = new UserPrincipal(1L, "thanh@example.com", UserRole.USER);
        var auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());

        Message<byte[]> validSub = createStompMessage(StompCommand.SUBSCRIBE, null, "/topic/tree", auth);
        assertNotNull(interceptor.preSend(validSub, dummyChannel));

        Message<byte[]> nullDestSub = createStompMessage(StompCommand.SUBSCRIBE, null, null, auth);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(nullDestSub, dummyChannel));

        Message<byte[]> forbiddenSub = createStompMessage(StompCommand.SUBSCRIBE, null, "/topic/admin", auth);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(forbiddenSub, dummyChannel));
    }

    @Test
    void clientSendShouldBeRejected() {
        UserPrincipal principal = new UserPrincipal(1L, "thanh@example.com", UserRole.USER);
        var auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());

        Message<byte[]> sendMsg = createStompMessage(StompCommand.SEND, null, "/app/tree", auth);
        assertThrows(MessageDeliveryException.class, () -> interceptor.preSend(sendMsg, dummyChannel));
    }

    private Message<byte[]> createStompMessage(
            StompCommand command,
            String authHeader,
            String destination,
            java.security.Principal user
    ) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setLeaveMutable(true);
        if (authHeader != null) {
            accessor.addNativeHeader(HttpHeaders.AUTHORIZATION, authHeader);
        }
        if (destination != null) {
            accessor.setDestination(destination);
        }
        if (user != null) {
            accessor.setUser(user);
        }
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private User createUser(Long id, String email, UserStatus status) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail(email);
        user.setRole(UserRole.USER);
        user.setStatus(status);
        return user;
    }

    private String createValidToken(Long id, String email) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail(email);
        user.setRole(UserRole.USER);
        return jwtService.generateAccessToken(user);
    }

    private String createExpiredToken() {
        // Sử dụng JwtService với exp = -10s không thể tạo trực tiếp vì Math.max(1L, ...), nên chờ 1.1s với token 1s
        JwtService shortLived = new JwtService(TEST_SECRET, 1000L, new ObjectMapper());
        User user = new User();
        ReflectionTestUtils.setField(user, "id", 1L);
        user.setEmail("expired@example.com");
        user.setRole(UserRole.USER);
        String token = shortLived.generateAccessToken(user);
        try {
            Thread.sleep(1100L);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return token;
    }
}
