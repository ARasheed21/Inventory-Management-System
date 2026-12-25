package com.example.inventory.application.commands;

import com.example.inventory.domain.valueobjects.Address;

public record CheckOutCartCommand(String customerId, Address shippingAddress) {
}
