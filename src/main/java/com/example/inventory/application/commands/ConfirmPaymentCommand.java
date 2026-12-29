package com.example.inventory.application.commands;

import com.example.inventory.application.ports.PaymentGateway.GatewayTransaction;

/** The transaction must come from the gateway itself: from a signed message, or from asking it. */
public record ConfirmPaymentCommand(GatewayTransaction transaction) {
}
