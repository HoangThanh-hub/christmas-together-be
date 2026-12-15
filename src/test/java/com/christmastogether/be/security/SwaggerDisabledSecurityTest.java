package com.christmastogether.be.security;

import com.christmastogether.be.controller.HealthController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HealthController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "springdoc.swagger-ui.enabled=false")
class SwaggerDisabledSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @Test
    void healthShouldRemainPublicWhenSwaggerDisabled() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk());
    }

    @Test
    void swaggerEndpointsShouldBeBlockedOutsideLocalEnvironment() throws Exception {
        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is4xxClientError());

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().is4xxClientError());
    }
}
