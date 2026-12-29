package com.example.inventory.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PaymentSessionResponse", description = "What the app needs to open the checkout screen of the payment service")
public record PaymentSessionResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = { "PAYMOB", "SIMULATED" },
                description = "PAYMOB: open its checkout with the two keys. SIMULATED (development only): there is no checkout, pay with POST /orders/{id}/payment",
                example = "PAYMOB") String provider,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Public key of the shop at the payment service",
                example = "egy_pk_test_abc123") String publicKey,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                description = "Opens the checkout for this payment, once. Start another session to try again",
                example = "egy_csk_test_abc123") String clientSecret) {

    /** Without the secret, so that it cannot end up in a log. */
    @Override
    public String toString() {
        return "PaymentSessionResponse[provider=" + provider + "]";
    }
}
