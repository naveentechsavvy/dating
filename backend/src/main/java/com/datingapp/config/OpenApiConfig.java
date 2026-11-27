package com.datingapp.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata. Docs are served at /swagger-ui.html and can be disabled with API_DOCS_ENABLED=false.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI apiInfo() {
        return new OpenAPI().info(new Info()
                .title("Dating App API")
                .version("v1")
                .description("REST API for the dating application mobile app and admin panel."));
    }
}
