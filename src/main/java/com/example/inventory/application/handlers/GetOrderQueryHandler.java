package com.example.inventory.application.handlers;

import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.queries.GetOrderQuery;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import org.springframework.stereotype.Component;

@Component
public class GetOrderQueryHandler {
    private final OrderRepository orderRepository;

    public GetOrderQueryHandler(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public OrderResponse handle(GetOrderQuery query) {
        Order order = OrderAccess.load(orderRepository, query.orderId(), query.requester());
        return OrderResponse.of(order);
    }
}
