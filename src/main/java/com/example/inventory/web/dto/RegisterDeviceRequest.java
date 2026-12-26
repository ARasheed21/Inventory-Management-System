package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "RegisterDeviceRequest", description = "Body for PUT /devices/current")
public record RegisterDeviceRequest(
        @Schema(description = "The Firebase installation id of the app on this phone, 1 to 255 characters") @NotBlank(message = "installationId is required") @Size(min = 1, max = 255, message = "installationId must have 1 to 255 characters") String installationId) {
}
