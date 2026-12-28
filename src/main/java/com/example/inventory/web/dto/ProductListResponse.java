package com.example.inventory.web.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ProductListResponse", description = "Paginated product catalog page")
public record ProductListResponse(
                @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Products on this page") List<ProductResponse> content,
                @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Total number of matching products", example = "42") long total,
                @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Current page number (0-based)", example = "0") int page,
                @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Page size", example = "20") int size) {
}
