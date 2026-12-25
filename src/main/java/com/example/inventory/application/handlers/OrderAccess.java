package com.example.inventory.application.handlers;

import com.example.inventory.application.Requester;
import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;

final class OrderAccess {

    private OrderAccess() {
    }

    /** Fails the same way for a missing order and for someone else's, so callers cannot probe for ids. */
    static Order load(OrderRepository orderRepository, String orderId, Requester requester) {
        return orderRepository.findById(orderId)
                .filter(requester::mayAccess)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
    }
}
