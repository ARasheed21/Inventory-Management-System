package com.example.inventory.web.dto;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderTimelineEntry", description = "One step in the life of an order")
public record OrderTimelineEntryResponse(
        @Schema(description = "Status the order got", example = "PAID") String status,

        @Schema(description = "When it got that status") Instant at) {
}
