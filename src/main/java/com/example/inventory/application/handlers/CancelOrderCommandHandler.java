package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import java.util.List;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.CancelOrderCommand;
import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.ProductRepository;

@Component
public class CancelOrderCommandHandler {
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final RetryingTransaction transaction;
    private final DomainEventPublisher eventPublisher;

    public CancelOrderCommandHandler(OrderRepository orderRepository, ProductRepository productRepository,
            RetryingTransaction transaction, DomainEventPublisher eventPublisher) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.transaction = transaction;
        this.eventPublisher = eventPublisher;
    }

    public OrderResponse handle(CancelOrderCommand command) {
        return transaction.execute(() -> cancel(command));
    }

    private OrderResponse cancel(CancelOrderCommand command) {
        Order order = OrderAccess.load(orderRepository, command.orderId(), command.requester());
        order.cancel();
        orderRepository.save(order);
        OrderStock.release(productRepository, List.of(order));
        eventPublisher.publishEventsOf(order);
        return new OrderResponse(order.getId(), order.getCustomerId(), order.getStatus().name(),
                order.getItems().stream()
                        .map(item -> item.unitPrice().amount().multiply(java.math.BigDecimal.valueOf(item.quantity())))
                        .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add),
                "USD", order.getCreatedAt(), order.getReservedUntil());
    }
}
