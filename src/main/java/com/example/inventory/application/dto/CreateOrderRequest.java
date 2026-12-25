package com.example.inventory.application.dto;

import java.util.List;

import com.example.inventory.domain.valueobjects.Address;

public record CreateOrderRequest(String customerId, List<CreateOrderItemRequest> items, Address shippingAddress) {
}
