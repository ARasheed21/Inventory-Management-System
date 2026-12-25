package com.example.inventory.application.handlers;

import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.queries.ListOrdersQuery;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ListOrdersQueryHandler {
    private final OrderRepository orderRepository;

    public ListOrdersQueryHandler(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public List<OrderResponse> handle(ListOrdersQuery query) {
        List<Order> orders = query.customerId() == null
                ? orderRepository.findAll()
                : orderRepository.findByCustomerId(query.customerId());
        return orders.stream()
                .filter(order -> query.status() == null || order.getStatus().name().equalsIgnoreCase(query.status()))
                .map(OrderResponse::of)
                .toList();
    }
}
