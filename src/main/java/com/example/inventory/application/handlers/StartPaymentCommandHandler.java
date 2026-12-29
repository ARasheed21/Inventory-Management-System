package com.example.inventory.application.handlers;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.CheckPaymentCommand;
import com.example.inventory.application.commands.StartPaymentCommand;
import com.example.inventory.application.dto.PaymentSession;
import com.example.inventory.application.ports.CustomerEmails;
import com.example.inventory.application.ports.PaymentGateway;
import com.example.inventory.application.ports.PaymentGateway.PaymentRequest;
import com.example.inventory.application.ports.PaymentGateway.StartedPayment;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.entities.Payment;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.PaymentRepository;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderStatus;

/**
 * Lets the customer pay for an order. The amount comes from the stored order. The customer gets the keys to the
 * checkout only after the payment is saved, so no money can arrive that we do not know about.
 */
@Component
public class StartPaymentCommandHandler {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentGateway gateway;
    private final CheckPaymentCommandHandler check;
    private final CustomerEmails customerEmails;
    private final RetryingTransaction transaction;

    public StartPaymentCommandHandler(OrderRepository orderRepository, PaymentRepository paymentRepository,
            PaymentGateway gateway, CheckPaymentCommandHandler check, CustomerEmails customerEmails,
            RetryingTransaction transaction) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.gateway = gateway;
        this.check = check;
        this.customerEmails = customerEmails;
        this.transaction = transaction;
    }

    public PaymentSession handle(StartPaymentCommand command) {
        ensurePayable(OrderAccess.load(orderRepository, command.orderId(), command.requester()));
        // The customer can have paid before, without the news having reached us. Then this must not take money again
        paymentRepository.findOpenIds(command.orderId())
                .forEach(paymentId -> check.handle(new CheckPaymentCommand(paymentId)));
        Order order = OrderAccess.load(orderRepository, command.orderId(), command.requester());
        ensurePayable(order);
        String paymentId = UUID.randomUUID().toString();
        Money amount = new Money(order.getTotalAmount(), order.getCurrency());

        StartedPayment started = gateway.start(new PaymentRequest(paymentId, amount, order.getShippingAddress(),
                customerEmails.of(order.getCustomerId()).orElse(null), order.getReservedUntil()));

        transaction.execute(() -> {
            // The order can have been cancelled while the gateway was answering
            ensurePayable(OrderAccess.load(orderRepository, command.orderId(), command.requester()));
            paymentRepository.save(Payment.start(paymentId, order.getId(), started.gatewayOrderId(), amount,
                    Instant.now()));
            return null;
        });
        return new PaymentSession(started.provider(), started.publicKey(), started.clientSecret());
    }

    private static void ensurePayable(Order order) {
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new IllegalStateException("The order is " + order.getStatus() + " and cannot be paid");
        }
        if (order.isReservationExpired(Instant.now())) {
            throw new IllegalStateException("Reservation expired for order: " + order.getId());
        }
    }
}
