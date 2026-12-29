package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ShippingAddress", description = "Where an order is delivered")
public record ShippingAddress(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Street and house number", example = "Tahrir Street 1") String street,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "City", example = "Cairo") String city,

        @Schema(description = "State, province or governorate", example = "Cairo Governorate") String state,

        @Schema(description = "Postal code", example = "11511") String postalCode,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Two-letter country code (ISO 3166-1 alpha-2)", example = "EG") String country,

        @Schema(description = "Full name of the person who receives the order. Older orders have none", example = "Mona Ali") String recipientName,

        @Schema(description = "Phone number of the recipient. Older orders have none", example = "+201001234567") String phone) {
}
