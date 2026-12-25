package com.example.inventory.application.commands;

import com.example.inventory.application.Requester;

public record CancelOrderCommand(String orderId, Requester requester) {
}
