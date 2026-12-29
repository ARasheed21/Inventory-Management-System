package com.example.inventory.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.example.inventory.domain.valueobjects.PaymentTransaction;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PaymentTransactionResponse", description = "One finished try to pay, for example with one card")
public record PaymentTransactionResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The payment service's own identifier, to find the transaction in its dashboard", example = "192036465") String id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Whether money arrived") boolean succeeded,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Amount", example = "25.00") BigDecimal amount,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Currency code", example = "EGP") String currency,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "NONE: nothing to refund. DUE: paid for nothing, and will be refunded. REQUESTED: the refund was requested but is not confirmed yet. REFUNDED: the customer got it back. STUCK: did not work for a day, so an admin must refund it in the dashboard of the payment service") PaymentTransaction.RefundStatus refundStatus,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "When the server learned of it") Instant createdAt) {

    static PaymentTransactionResponse of(PaymentTransaction transaction) {
        return new PaymentTransactionResponse(transaction.id(), transaction.succeeded(),
                transaction.amount().amount(), transaction.amount().currency(), transaction.refundStatus(),
                transaction.createdAt());
    }
}
