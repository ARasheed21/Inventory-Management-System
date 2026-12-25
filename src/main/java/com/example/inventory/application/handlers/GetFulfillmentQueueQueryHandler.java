package com.example.inventory.application.handlers;

import java.util.Set;

import org.springframework.stereotype.Component;

import com.example.inventory.application.dto.OrderPage;
import com.example.inventory.application.queries.GetFulfillmentQueueQuery;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.OrderRepository.SortOrder;
import com.example.inventory.domain.valueobjects.OrderStatus;

@Component
public class GetFulfillmentQueueQueryHandler {

    private static final Set<OrderStatus> OPEN_WORK = Set.of(OrderStatus.PAID, OrderStatus.SHIPPED);
    private static final Set<OrderStatus> VISIBLE = Set.of(OrderStatus.PAID, OrderStatus.SHIPPED,
            OrderStatus.DELIVERED);

    private final OrderRepository orderRepository;

    public GetFulfillmentQueueQueryHandler(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public OrderPage handle(GetFulfillmentQueueQuery query) {
        // Delivered orders only on request: they pile up, and the oldest come first
        Set<OrderStatus> statuses = OrderStatus.parse(query.status())
                .map(status -> VISIBLE.contains(status) ? Set.of(status) : Set.<OrderStatus>of())
                .orElse(OPEN_WORK);
        return OrderPage.of(orderRepository.search(null, statuses, SortOrder.OLDEST_FIRST,
                query.page(), query.size()));
    }
}
