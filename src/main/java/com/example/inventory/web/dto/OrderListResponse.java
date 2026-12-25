package com.example.inventory.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderListResponse", description = "One page of orders")
public record OrderListResponse(
        @Schema(description = "Orders on this page") List<OrderResponse> content,
        @Schema(description = "Total number of matching orders", example = "42") long total,
        @Schema(description = "Current page number (0-based)", example = "0") int page,
        @Schema(description = "Page size", example = "20") int size) {
}
