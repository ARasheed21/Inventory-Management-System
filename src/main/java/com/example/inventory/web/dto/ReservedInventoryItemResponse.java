package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReservedInventoryItem", description = "Stock of a product and how much of it unpaid orders hold")
public record ReservedInventoryItemResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Product identifier", example = "SKU-001") String productId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Product name", example = "Desk Lamp") String name,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Units on the shelf, including reserved ones", example = "25") int quantityInStock,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Units reserved by unpaid orders", example = "3") int quantityReserved,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Units a customer can still order", example = "22") int quantityAvailable) {
}
