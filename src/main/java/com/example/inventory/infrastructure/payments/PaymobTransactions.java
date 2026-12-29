package com.example.inventory.infrastructure.payments;

import java.math.BigDecimal;
import java.util.Optional;

import com.example.inventory.application.ports.PaymentGateway.GatewayTransaction;
import com.example.inventory.domain.valueobjects.Money;
import com.fasterxml.jackson.databind.JsonNode;

/** Reads Paymob's description of a transaction, which is the same in a callback and in an answer. */
final class PaymobTransactions {

    private PaymobTransactions() {
    }

    /**
     * Empty for everything but a finished try to pay. Refunds and cancellations also arrive as successful
     * transactions, some of them with the id of the payment, and must never count as money for us.
     */
    static Optional<GatewayTransaction> read(JsonNode transaction, PaymobSettings settings) {
        if (isTrue(transaction, "pending") || isTrue(transaction, "has_parent_transaction")
                || isTrue(transaction, "is_refunded") || isTrue(transaction, "is_voided")
                || isTrue(transaction, "is_auth") || isTrue(transaction, "is_capture")) {
            return Optional.empty();
        }
        JsonNode cents = transaction.path("amount_cents");
        String id = transaction.path("id").asText();
        String orderId = transaction.path("order").path("id").asText();
        String currency = transaction.path("currency").asText();
        if (id.isBlank() || orderId.isBlank() || currency.isBlank() || !cents.isIntegralNumber()
                || cents.bigIntegerValue().signum() < 0) {
            return Optional.empty();
        }
        return Optional.of(new GatewayTransaction(id, orderId,
                isTrue(transaction, "success") && !isTrue(transaction, "error_occured"),
                new Money(new BigDecimal(cents.bigIntegerValue(), 2), currency),
                settings.integrationIds().contains(transaction.path("integration_id").asLong())));
    }

    /** A void takes back a payment of the same day. Paymob also calls a transaction refunded when only a part was. */
    static boolean isWhollyRefunded(JsonNode transaction) {
        JsonNode back = transaction.path("refunded_amount_cents");
        return isTrue(transaction, "is_voided") || isTrue(transaction, "is_refunded")
                && (!back.isNumber() || back.asLong() >= transaction.path("amount_cents").asLong());
    }

    /** Only when Paymob says so. A missing field says nothing. */
    static boolean isDeclined(JsonNode transaction) {
        JsonNode success = transaction.path("success");
        return success.isBoolean() && !success.asBoolean() && !isTrue(transaction, "pending");
    }

    private static boolean isTrue(JsonNode transaction, String field) {
        return transaction.path(field).asBoolean();
    }
}
