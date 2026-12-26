package com.example.inventory.application.handlers;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.example.inventory.application.dto.OrderTimelineEntry;
import com.example.inventory.application.ports.OrderHistory;
import com.example.inventory.application.queries.GetOrderTimelineQuery;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.valueobjects.OrderStatus;

@Component
public class GetOrderTimelineQueryHandler {

    private final OrderRepository orderRepository;
    private final OrderHistory orderHistory;

    public GetOrderTimelineQueryHandler(OrderRepository orderRepository, OrderHistory orderHistory) {
        this.orderRepository = orderRepository;
        this.orderHistory = orderHistory;
    }

    /** Each status the order has had, with the time it got it, oldest first. */
    public List<OrderTimelineEntry> handle(GetOrderTimelineQuery query) {
        Order order = OrderAccess.load(orderRepository, query.orderId(), query.requester());
        Map<OrderStatus, Instant> firstTimes = new LinkedHashMap<>();
        firstTimes.put(OrderStatus.PENDING, order.getCreatedAt());
        orderHistory.statusesOf(order.getId()).forEach(entry -> firstTimes.putIfAbsent(entry.status(), entry.at()));
        // Without a record of the last change, the order itself still knows it
        firstTimes.putIfAbsent(order.getStatus(), order.getUpdatedAt());
        return firstTimes.entrySet().stream()
                .map(step -> new OrderTimelineEntry(step.getKey(), step.getValue()))
                .toList();
    }
}
