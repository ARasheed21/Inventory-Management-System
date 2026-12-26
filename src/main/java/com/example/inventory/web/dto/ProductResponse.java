package com.example.inventory.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ProductResponse", description = "Product payload returned by the REST API")
public record ProductResponse(
        @Schema(description = "Product identifier", example = "SKU-001") String id,
        @Schema(description = "Product name", example = "Desk Lamp") String name,
        @Schema(description = "Product description", example = "Compact desk lamp") String description,
        @Schema(description = "Unit price", example = "45.00") String price,
        @Schema(description = "Currency code", example = "USD") String currency,
        @Schema(description = "Units on the shelf, including those reserved by unpaid orders", example = "25") int quantityInStock,
        @Schema(description = "Units a customer can still order: on the shelf minus reserved", example = "22") int quantityAvailable,
        @Schema(description = "Product category", example = "lighting", nullable = true) String category,
        @Schema(description = "Changes with every update. Send it back when updating the product to detect a stale form", example = "3") long version,
        @Schema(description = "Photos in display order, at most 5. The first one is the cover. Empty for a product without photos") List<ProductImageResponse> images) {
}
