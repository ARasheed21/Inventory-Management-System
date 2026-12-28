package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "AuthResponse", description = "JWT token pair returned by login and refresh flows")
public record AuthResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "JWT access token; send as Authorization: Bearer <accessToken>") String accessToken,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "JWT refresh token; works once with POST /auth/refresh, and ends the login with POST /auth/logout") String refreshToken,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Access token lifetime in seconds", example = "900") long expiresIn) {
}
