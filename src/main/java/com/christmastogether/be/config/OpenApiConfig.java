package com.christmastogether.be.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình tài liệu API OpenAPI / Swagger UI.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI christmasTogetherOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Christmas Together API")
                        .version("v1")
                        .description("Backend API cho không gian trang trí cây thông Noel cộng đồng Christmas Together."));
    }
}
