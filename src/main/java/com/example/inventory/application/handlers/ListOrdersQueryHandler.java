package com.example.inventory.application.handlers;

import java.util.EnumSet;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.example.inventory.application.dto.OrderPage;
import com.example.inventory.application.queries.ListOrdersQuery;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.OrderRepository.SortOrder;
import com.example.inventory.domain.valueobjects.OrderStatus;

@Component
public class ListOrdersQueryHandler {
    private final OrderRepository orderRepository;

    public ListOrdersQueryHandler(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public OrderPage handle(ListOrdersQuery query) {
        Set<OrderStatus> statuses = OrderStatus.parse(query.status()).map(Set::of)
                .orElse(EnumSet.allOf(OrderStatus.class));
        return OrderPage.of(orderRepository.search(query.customerId(), statuses, SortOrder.NEWEST_FIRST,
                query.page(), query.size()));
    }
}
