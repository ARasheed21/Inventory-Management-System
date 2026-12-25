package com.example.inventory.web.dto;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderItemResponse", description = "One line of an order, as it was when the order was placed")
public record OrderItemResponse(
        @Schema(description = "Product identifier", example = "SKU-001") String productId,

        @Schema(description = "Product name when the order was placed", example = "Desk lamp") String productName,

        @Schema(description = "Stock keeping unit", example = "SKU-001") String sku,

        @Schema(description = "Ordered quantity", example = "2") int quantity,

        @Schema(description = "Price of one unit when the order was placed", example = "12.50") BigDecimal unitPrice) {
}
