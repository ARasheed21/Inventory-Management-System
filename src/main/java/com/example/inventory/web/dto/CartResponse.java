package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CartResponse", description = "Cart item returned to the client")
public record CartResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Cart item identifier") String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Username of the owner", example = "customer") String customerId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Product identifier", example = "SKU-001") String productId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Quantity in the cart", example = "2") int quantity) {
}
