package com.example.inventory.application.ports;

import com.example.inventory.domain.entities.Order;

public interface DomainEventPublisher {

    /**
     * Announces what happened to an order. Call it inside the transaction that saves the order; listeners
     * hear about it only once that transaction has committed.
     */
    void publishEventsOf(Order order);
}
