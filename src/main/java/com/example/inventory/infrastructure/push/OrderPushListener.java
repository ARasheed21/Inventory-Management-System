package com.example.inventory.infrastructure.push;

import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.example.inventory.domain.events.OrderDeliveredEvent;
import com.example.inventory.domain.events.OrderShippedEvent;

/** Writes the message in the transaction that changes the order. PushDeliveryJob sends it. */
@Component
public class OrderPushListener {

    private static final Duration WORTH_KNOWING = Duration.ofDays(3);

    private final PushMessages messages;

    public OrderPushListener(PushMessages messages) {
        this.messages = messages;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void on(OrderShippedEvent event) {
        messages.add(event.orderId(), PushMessageType.ORDER_SHIPPED, Instant.now().plus(WORTH_KNOWING));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void on(OrderDeliveredEvent event) {
        messages.add(event.orderId(), PushMessageType.ORDER_DELIVERED, Instant.now().plus(WORTH_KNOWING));
    }
}
