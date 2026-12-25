package com.example.inventory.application.commands;

import com.example.inventory.application.Requester;

public record ProcessPaymentCommand(String orderId, Requester requester) {
}
