package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "ShippingAddress", description = "Where an order is delivered")
public record ShippingAddress(
        @Schema(description = "Street and house number", example = "Tahrir Street 1")
        @NotBlank(message = "street is required")
        @Size(max = 255, message = "street must be at most 255 characters") String street,

        @Schema(description = "City", example = "Cairo")
        @NotBlank(message = "city is required")
        @Size(max = 255, message = "city must be at most 255 characters") String city,

        @Schema(description = "State, province or governorate", example = "Cairo Governorate", nullable = true)
        @Size(max = 255, message = "state must be at most 255 characters") String state,

        @Schema(description = "Postal code", example = "11511", nullable = true)
        @Size(max = 255, message = "postalCode must be at most 255 characters") String postalCode,

        @Schema(description = "Two-letter country code (ISO 3166-1 alpha-2)", example = "EG")
        @NotBlank(message = "country is required")
        @Pattern(regexp = "[A-Z]{2}", message = "country must be a two-letter code such as EG") String country) {
}
