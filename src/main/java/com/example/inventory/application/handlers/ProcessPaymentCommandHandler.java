package com.example.inventory.application.handlers;

import java.time.Instant;

import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.ProcessPaymentCommand;
import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.application.ports.PaymentFailureNotifier;
import com.example.inventory.application.ports.PaymentGateway;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.ProductRepository;

/** Pays by saying so. Only for development, where no real money moves. */
@Component
public class ProcessPaymentCommandHandler {
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final RetryingTransaction transaction;
    private final DomainEventPublisher eventPublisher;
    private final PaymentFailureNotifier paymentFailureNotifier;
    private final PaymentGateway gateway;

    public ProcessPaymentCommandHandler(OrderRepository orderRepository, ProductRepository productRepository,
            RetryingTransaction transaction, DomainEventPublisher eventPublisher,
            PaymentFailureNotifier paymentFailureNotifier, PaymentGateway gateway) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.transaction = transaction;
        this.eventPublisher = eventPublisher;
        this.paymentFailureNotifier = paymentFailureNotifier;
        this.gateway = gateway;
    }

    public OrderResponse handle(ProcessPaymentCommand command) {
        if (gateway.takesRealPayments()) {
            throw new IllegalStateException("Orders are paid through a payment session");
        }
        return transaction.execute(() -> pay(command));
    }

    private OrderResponse pay(ProcessPaymentCommand command) {
        Order order = OrderAccess.load(orderRepository, command.orderId(), command.requester());
        try {
            ensurePayable(order);
            order.pay();
            orderRepository.save(order);
            OrderStock.deduct(productRepository, order);
        } catch (IllegalStateException ex) {
            paymentFailureNotifier.notifyPaymentFailed(order.getId(), order.getCustomerId(), ex.getMessage());
            throw ex;
        }
        eventPublisher.publishEventsOf(order);
        return OrderResponse.of(order);
    }

    private void ensurePayable(Order order) {
        if (order.isReservationExpired(Instant.now())) {
            throw new IllegalStateException("Reservation expired for order: " + order.getId());
        }
    }
}
