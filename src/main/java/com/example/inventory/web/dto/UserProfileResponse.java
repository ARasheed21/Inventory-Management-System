package com.example.inventory.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserProfileResponse", description = "The account that an access token belongs to")
public record UserProfileResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Account identifier", example = "0b0f7f0e-6d0f-4a53-9f43-4f1f6f1c2d3e") String userId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Username", example = "warehouse") String username,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Email address", example = "warehouse@example.com") String email,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Roles of the account: ROLE_ADMIN, ROLE_WAREHOUSE or ROLE_CUSTOMER", example = "[\"ROLE_WAREHOUSE\"]") List<String> roles) {
}
