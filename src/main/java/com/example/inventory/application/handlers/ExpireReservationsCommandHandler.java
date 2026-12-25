package com.example.inventory.application.handlers;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.ExpireReservationsCommand;
import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.ProductRepository;

@Component
public class ExpireReservationsCommandHandler {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final RetryingTransaction transaction;
    private final DomainEventPublisher eventPublisher;

    public ExpireReservationsCommandHandler(OrderRepository orderRepository, ProductRepository productRepository,
            RetryingTransaction transaction, DomainEventPublisher eventPublisher) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.transaction = transaction;
        this.eventPublisher = eventPublisher;
    }

    /** Expires the orders together, or none of them. Orders paid or cancelled in the meantime are left alone. */
    public void handle(ExpireReservationsCommand command) {
        transaction.execute(() -> {
            Instant now = Instant.now();
            List<Order> expired = orderRepository.findByIds(command.orderIds()).stream()
                    .filter(order -> order.isReservationExpired(now))
                    .toList();
            expired.forEach(Order::expireReservation);
            orderRepository.saveAll(expired);
            OrderStock.release(productRepository, expired);
            expired.forEach(eventPublisher::publishEventsOf);
            return null;
        });
    }
}
