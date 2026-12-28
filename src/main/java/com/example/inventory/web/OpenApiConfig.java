package com.example.inventory.web;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;

@Configuration
public class OpenApiConfig {

    private static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI apiOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Inventory Management System API")
                        .version("0.1.0")
                        .description("""
                                Backend contract for the Inventory Management System frontend clients.

                                All paths are relative to the server address, which ends in /api.

                                Authentication: obtain a JWT via POST /auth/login or POST /auth/register,
                                then send `Authorization: Bearer <accessToken>` on every protected call.
                                Refresh tokens are exchanged at POST /auth/refresh.

                                Real-time updates are delivered over STOMP over WebSocket at /api/ws
                                (see ws/asyncapi-ws.md in the contracts repository) - they are not part of this
                                OpenAPI document."""))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME,
                        new SecurityScheme()
                                .name(BEARER_SCHEME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }

    /** Says once what every error looks like, so that no endpoint can forget it. */
    @Bean
    public OpenApiCustomizer standardErrors() {
        return api -> api.getPaths().values().stream()
                .flatMap(path -> path.readOperations().stream())
                .flatMap(operation -> operation.getResponses().entrySet().stream())
                .filter(response -> response.getKey().startsWith("4"))
                .forEach(response -> response.getValue().setContent(new Content().addMediaType(
                        MediaType.APPLICATION_JSON_VALUE,
                        new io.swagger.v3.oas.models.media.MediaType()
                                .schema(new Schema<>().$ref("#/components/schemas/ApiError")))));
    }
}
