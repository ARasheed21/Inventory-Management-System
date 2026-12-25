package com.example.inventory.application.handlers;

import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.DeliverOrderCommand;
import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import org.springframework.stereotype.Component;

@Component
public class DeliverOrderCommandHandler {
    private final OrderRepository orderRepository;
    private final RetryingTransaction transaction;
    private final DomainEventPublisher eventPublisher;

    public DeliverOrderCommandHandler(OrderRepository orderRepository, RetryingTransaction transaction,
            DomainEventPublisher eventPublisher) {
        this.orderRepository = orderRepository;
        this.transaction = transaction;
        this.eventPublisher = eventPublisher;
    }

    public OrderResponse handle(DeliverOrderCommand command) {
        return transaction.execute(() -> deliver(command));
    }

    private OrderResponse deliver(DeliverOrderCommand command) {
        Order order = orderRepository.findById(command.orderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + command.orderId()));
        order.deliver();
        orderRepository.save(order);
        eventPublisher.publishEventsOf(order);
        return new OrderResponse(order.getId(), order.getCustomerId(), order.getStatus().name(),
                order.getItems().stream()
                        .map(item -> item.unitPrice().amount().multiply(java.math.BigDecimal.valueOf(item.quantity())))
                        .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add),
                "USD", order.getCreatedAt(), order.getReservedUntil());
    }
}
