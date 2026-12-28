package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.queries.GetFulfillmentOrderQuery;
import com.example.inventory.domain.repositories.OrderRepository;

@Component
public class GetFulfillmentOrderQueryHandler {

    private final OrderRepository orderRepository;

    public GetFulfillmentOrderQueryHandler(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    /** Any customer's order, but only one that the fulfillment queue can list. */
    public OrderResponse handle(GetFulfillmentOrderQuery query) {
        return orderRepository.findById(query.orderId())
                .filter(order -> GetFulfillmentQueueQueryHandler.VISIBLE.contains(order.getStatus()))
                .map(OrderResponse::of)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + query.orderId()));
    }
}
