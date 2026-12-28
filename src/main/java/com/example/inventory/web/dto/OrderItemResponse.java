package com.example.inventory.web.dto;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderItemResponse", description = "One line of an order, as it was when the order was placed")
public record OrderItemResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Product identifier", example = "SKU-001") String productId,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Product name when the order was placed", example = "Desk lamp") String productName,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Stock keeping unit", example = "SKU-001") String sku,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Ordered quantity", example = "2") int quantity,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Price of one unit when the order was placed", example = "12.50") BigDecimal unitPrice) {
}
