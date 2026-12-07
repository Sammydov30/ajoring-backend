package com.ajoring.api.shared.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata. The generated {@code /v3/api-docs} (and Swagger UI) is the
 * contract the web, admin and mobile clients generate their typed clients from.
 * A bearer-JWT security scheme is declared now so it is ready when auth lands.
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI ajoRingOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("AjoRing API")
                        .description("Cooperative microfinance banking API")
                        .version("v1"))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}
