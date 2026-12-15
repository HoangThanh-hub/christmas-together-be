package com.christmastogether.be.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Cấu hình bảo mật cơ bản cho giai đoạn Foundation:
 * - Luôn mở công khai endpoint kiểm tra sức khỏe (/api/v1/health).
 * - Chỉ mở Swagger/OpenAPI khi springdoc.swagger-ui.enabled=true (môi trường local).
 * - Các endpoint còn lại mặc định yêu cầu xác thực.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final boolean swaggerEnabled;

    public SecurityConfig(@Value("${springdoc.swagger-ui.enabled:false}") boolean swaggerEnabled) {
        this.swaggerEnabled = swaggerEnabled;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers("/api/v1/health").permitAll();
                    if (swaggerEnabled) {
                        auth.requestMatchers(
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .build();
    }
}
