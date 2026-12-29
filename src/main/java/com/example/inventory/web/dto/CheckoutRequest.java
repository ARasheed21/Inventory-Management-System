package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@Schema(name = "CheckoutRequest", description = "Payload used to order everything in the cart")
public record CheckoutRequest(
        @Schema(description = "Where to deliver the order") @NotNull(message = "shippingAddress is required") @Valid ShippingAddressRequest shippingAddress) {
}
