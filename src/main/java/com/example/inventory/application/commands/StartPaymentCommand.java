package com.example.inventory.application.commands;

import com.example.inventory.application.Requester;

public record StartPaymentCommand(String orderId, Requester requester) {
}
