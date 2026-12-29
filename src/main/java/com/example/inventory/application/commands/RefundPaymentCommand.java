package com.example.inventory.application.commands;

/** For money that paid for nothing. */
public record RefundPaymentCommand(String transactionId) {
}
