package com.example.inventory.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderResponse", description = "Order payload returned by the REST API")
public record OrderResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Order identifier", example = "ord-123") String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Customer identifier", example = "customer-001") String customerId,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Order lifecycle status", example = "PENDING") String status,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Order total amount", example = "25.00") BigDecimal totalAmount,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Currency code", example = "USD") String currency,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Order creation timestamp") Instant createdAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Reservation expiry timestamp") Instant reservedUntil,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Server-computed seconds left before the reservation expires (0 when not pending)")
        long reservationSecondsRemaining,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Where the order is delivered") ShippingAddress shippingAddress,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "What was ordered") List<OrderItemResponse> items) {
}
