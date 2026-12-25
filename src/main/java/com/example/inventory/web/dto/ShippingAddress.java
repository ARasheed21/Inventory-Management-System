package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "ShippingAddress", description = "Where an order is delivered")
public record ShippingAddress(
        @Schema(description = "Street and house number", example = "Tahrir Street 1")
        @NotBlank(message = "street is required")
        @Size(max = 255, message = "street must be at most 255 characters")
        @Pattern(regexp = NO_CONTROL_CHARACTERS, message = "street must not contain control characters") String street,

        @Schema(description = "City", example = "Cairo")
        @NotBlank(message = "city is required")
        @Size(max = 255, message = "city must be at most 255 characters")
        @Pattern(regexp = NO_CONTROL_CHARACTERS, message = "city must not contain control characters") String city,

        @Schema(description = "State, province or governorate", example = "Cairo Governorate")
        @Size(max = 255, message = "state must be at most 255 characters")
        @Pattern(regexp = NO_CONTROL_CHARACTERS, message = "state must not contain control characters") String state,

        @Schema(description = "Postal code", example = "11511")
        @Size(max = 255, message = "postalCode must be at most 255 characters")
        @Pattern(regexp = NO_CONTROL_CHARACTERS, message = "postalCode must not contain control characters") String postalCode,

        @Schema(description = "Two-letter country code (ISO 3166-1 alpha-2)", example = "EG")
        @NotBlank(message = "country is required")
        @Pattern(regexp = "^[A-Z]{2}$", message = "country must be a two-letter code such as EG") String country) {

    private static final String NO_CONTROL_CHARACTERS = "^[^\\x00-\\x1F\\x7F]*$";
}
