package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "InventoryResponse", description = "Inventory payload returned by the REST API")
public record InventoryResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Product identifier", example = "SKU-001")
        String productId,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Product name", example = "Widget")
        String name,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Current stock quantity", example = "25")
        int quantityInStock) {
}
