package com.example.inventory.application.dto;

import java.time.Instant;

import com.example.inventory.domain.valueobjects.OrderStatus;

public record OrderTimelineEntry(OrderStatus status, Instant at) {
}
