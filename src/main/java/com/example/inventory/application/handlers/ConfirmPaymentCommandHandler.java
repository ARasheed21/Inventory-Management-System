package com.example.inventory.application.handlers;

import java.time.Instant;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.ConfirmPaymentCommand;
import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.application.ports.PaymentGateway.GatewayTransaction;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.entities.Payment;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.PaymentRepository;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.domain.valueobjects.OrderStatus;
import com.example.inventory.domain.valueobjects.PaymentTransaction;
import com.example.inventory.domain.valueobjects.PaymentTransaction.RefundStatus;

/** The only way in which real money makes an order paid. The same news can come any number of times, in any order. */
@Component
public class ConfirmPaymentCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(ConfirmPaymentCommandHandler.class);

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final RetryingTransaction transaction;
    private final DomainEventPublisher eventPublisher;

    public ConfirmPaymentCommandHandler(PaymentRepository paymentRepository, OrderRepository orderRepository,
            ProductRepository productRepository, RetryingTransaction transaction,
            DomainEventPublisher eventPublisher) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.transaction = transaction;
        this.eventPublisher = eventPublisher;
    }

    public void handle(ConfirmPaymentCommand command) {
        GatewayTransaction news = command.transaction();
        Optional<PaymentTransaction> recorded = transaction.execute(() -> confirm(news));
        recorded.filter(result -> result.refundStatus() == RefundStatus.DUE)
                .ifPresent(result -> log.error("Transaction {} of payment {} paid for nothing and must be refunded",
                        result.id(), result.paymentId()));
    }

    /** Empty when there is nothing new, or when the payment is not one of ours. */
    private Optional<PaymentTransaction> confirm(GatewayTransaction news) {
        Payment payment = paymentRepository.findByGatewayOrderIdForUpdate(news.gatewayOrderId()).orElse(null);
        if (payment == null || isKnown(news)) {
            return Optional.empty();
        }
        RefundStatus refund = RefundStatus.NONE;
        if (news.succeeded()) {
            payment.succeed();
            paymentRepository.save(payment);
            boolean asAgreed = news.offeredMethod() && news.amount().equals(payment.getAmount());
            refund = asAgreed && payOrder(payment.getOrderId()) ? RefundStatus.NONE : RefundStatus.DUE;
        }
        PaymentTransaction result = new PaymentTransaction(news.id(), payment.getId(), news.succeeded(),
                news.amount(), refund, Instant.now());
        paymentRepository.saveTransaction(result);
        return Optional.of(result);
    }

    /** A success is final. A failure is not, if the gateway later says that the money did arrive. */
    private boolean isKnown(GatewayTransaction news) {
        return paymentRepository.findTransaction(news.id())
                .filter(known -> known.succeeded() || !news.succeeded())
                .isPresent();
    }

    /**
     * False when the order was paid or cancelled before. The time does not matter: as long as the order is pending,
     * its units are still reserved.
     */
    private boolean payOrder(String orderId) {
        Order order = orderRepository.findById(orderId).orElseThrow();
        if (order.getStatus() != OrderStatus.PENDING) {
            return false;
        }
        order.pay();
        orderRepository.save(order);
        OrderStock.deduct(productRepository, order);
        eventPublisher.publishEventsOf(order);
        return true;
    }
}
