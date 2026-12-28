package com.example.inventory.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderListResponse", description = "One page of orders")
public record OrderListResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Orders on this page") List<OrderResponse> content,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Total number of matching orders", example = "42") long total,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Current page number (0-based)", example = "0") int page,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Page size", example = "20") int size) {
}
