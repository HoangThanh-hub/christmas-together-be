package com.christmastogether.be.security;

import com.christmastogether.be.common.ApiResponse;
import com.christmastogether.be.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * Cấu hình bảo mật Spring Security:
 * - Stateless session kết hợp JWT Bearer Authentication.
 * - Mở công khai: /api/v1/health, /api/v1/auth/register, /api/v1/auth/login, /api/v1/auth/refresh
 *   và Swagger UI (chỉ khi springdoc.swagger-ui.enabled=true ở môi trường local).
 * - Các endpoint còn lại (bao gồm /api/v1/auth/logout, /api/v1/users/me) yêu cầu xác thực.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final boolean swaggerEnabled;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    public SecurityConfig(
            @Value("${springdoc.swagger-ui.enabled:false}") boolean swaggerEnabled,
            JwtService jwtService,
            ObjectMapper objectMapper
    ) {
        this.swaggerEnabled = swaggerEnabled;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.setCharacterEncoding("UTF-8");
                            ApiResponse<Void> body = ApiResponse.error(
                                    ErrorCode.UNAUTHORIZED.name(),
                                    ErrorCode.UNAUTHORIZED.getDefaultMessage()
                            );
                            response.getWriter().write(objectMapper.writeValueAsString(body));
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.setCharacterEncoding("UTF-8");
                            ApiResponse<Void> body = ApiResponse.error(
                                    ErrorCode.FORBIDDEN.name(),
                                    ErrorCode.FORBIDDEN.getDefaultMessage()
                            );
                            response.getWriter().write(objectMapper.writeValueAsString(body));
                        })
                )
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(
                            "/api/v1/health",
                            "/api/v1/auth/register",
                            "/api/v1/auth/login",
                            "/api/v1/auth/google",
                            "/api/v1/auth/refresh",
                            "/ws"
                    ).permitAll();
                    if (swaggerEnabled) {
                        auth.requestMatchers(
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(new JwtAuthenticationFilter(jwtService), UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
