package com.example.inventory.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.domain.valueobjects.OrderItem;

public record OrderResponse(
        String id,
        String customerId,
        String status,
        BigDecimal totalAmount,
        String currency,
        Instant createdAt,
        Instant reservedUntil,
        Address shippingAddress,
        List<OrderItem> items) {

    public static OrderResponse of(Order order) {
        return new OrderResponse(order.getId(), order.getCustomerId(), order.getStatus().name(),
                order.getTotalAmount(), order.getCurrency(), order.getCreatedAt(), order.getReservedUntil(),
                order.getShippingAddress(), order.getItems());
    }
}
