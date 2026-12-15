package com.christmastogether.be.controller;

import com.christmastogether.be.dto.auth.AuthResponse;
import com.christmastogether.be.dto.user.UserResponse;
import com.christmastogether.be.entity.User;
import com.christmastogether.be.entity.UserRole;
import com.christmastogether.be.entity.UserStatus;
import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import com.christmastogether.be.security.JwtAuthenticationFilter;
import com.christmastogether.be.security.JwtService;
import com.christmastogether.be.security.SecurityConfig;
import com.christmastogether.be.service.AuthService;
import com.christmastogether.be.service.UserService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AuthController.class, UserController.class})
@Import({SecurityConfig.class, JwtService.class})
class AuthAndUserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private UserService userService;

    @Test
    void registerShouldReturn201WhenValid() throws Exception {
        UserResponse user = new UserResponse(1L, "user@example.com", "Thanh", null, false,
                UserStatus.ACTIVE, UserRole.USER, Instant.now());
        AuthResponse auth = AuthResponse.of("jwt-access", "refresh-1", 900, user);
        when(authService.register(any())).thenReturn(auth);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"StrongPass123\",\"displayName\":\"Thanh\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").value("jwt-access"))
                .andExpect(jsonPath("$.data.user.email").value("user@example.com"));
    }

    @Test
    void registerShouldReturn400WhenPayloadInvalid() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"123\",\"displayName\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.email").exists())
                .andExpect(jsonPath("$.data.password").exists())
                .andExpect(jsonPath("$.data.displayName").exists());
    }

    @Test
    void registerShouldReturn409WhenEmailAlreadyExists() throws Exception {
        when(authService.register(any())).thenThrow(new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dup@example.com\",\"password\":\"StrongPass123\",\"displayName\":\"Thanh\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void loginShouldHandleSuccessWrongPasswordAndLockedAccount() throws Exception {
        UserResponse user = new UserResponse(1L, "user@example.com", "Thanh", null, false,
                UserStatus.ACTIVE, UserRole.USER, Instant.now());
        when(authService.login(any()))
                .thenReturn(AuthResponse.of("jwt-access", "refresh-1", 900, user))
                .thenThrow(new BusinessException(ErrorCode.INVALID_CREDENTIALS))
                .thenThrow(new BusinessException(ErrorCode.ACCOUNT_LOCKED));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("jwt-access"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"user@example.com\",\"password\":\"WrongPass\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"locked@example.com\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_LOCKED"));
    }

    @Test
    void refreshShouldReturn200Or401WhenInvalid() throws Exception {
        UserResponse user = new UserResponse(1L, "user@example.com", "Thanh", null, false,
                UserStatus.ACTIVE, UserRole.USER, Instant.now());
        when(authService.refresh(any()))
                .thenReturn(AuthResponse.of("jwt-new", "refresh-new", 900, user))
                .thenThrow(new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"valid-refresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refreshToken").value("refresh-new"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"revoked-or-expired\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    void logoutShouldRequireAuthenticationAndRevokeToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"some-refresh\"}"))
                .andExpect(status().isUnauthorized());

        String token = createAccessToken(1L, "user@example.com");
        doNothing().when(authService).logout(any(), eq(1L));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"some-refresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void usersMeShouldRequireValidBearerTokenAndReturnSafeUserInfo() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        String token = createAccessToken(1L, "user@example.com");
        UserResponse user = new UserResponse(1L, "user@example.com", "Thanh", null, false,
                UserStatus.ACTIVE, UserRole.USER, Instant.now());
        when(userService.getCurrentUser(1L)).thenReturn(user);

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.email").value("user@example.com"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
    }

    private String createAccessToken(Long userId, String email) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", userId);
        user.setEmail(email);
        user.setRole(UserRole.USER);
        return jwtService.generateAccessToken(user);
    }
}
