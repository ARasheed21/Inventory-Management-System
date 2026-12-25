package com.example.inventory.domain.events;

import java.time.Instant;

public record ReservationExpiredEvent(String orderId, String customerId, Instant occurredAt) implements DomainEvent {
}
