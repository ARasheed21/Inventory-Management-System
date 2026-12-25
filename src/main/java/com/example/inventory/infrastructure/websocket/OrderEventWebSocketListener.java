package com.example.inventory.infrastructure.websocket;

import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.example.inventory.domain.events.OrderCancelledEvent;
import com.example.inventory.domain.events.OrderDeliveredEvent;
import com.example.inventory.domain.events.OrderPaidEvent;
import com.example.inventory.domain.events.OrderShippedEvent;
import com.example.inventory.domain.events.ReservationExpiredEvent;

/** Tells clients about order changes, only after they are committed. Payloads: contracts/ws/asyncapi-ws.md. */
@Component
public class OrderEventWebSocketListener {

    private final OrderWebSocketService orderWebSocketService;

    public OrderEventWebSocketListener(OrderWebSocketService orderWebSocketService) {
        this.orderWebSocketService = orderWebSocketService;
    }

    @TransactionalEventListener
    public void on(OrderPaidEvent event) {
        publishStatus(event.orderId(), "PAID");
    }

    @TransactionalEventListener
    public void on(OrderCancelledEvent event) {
        publishStatus(event.orderId(), "CANCELLED");
    }

    @TransactionalEventListener
    public void on(OrderShippedEvent event) {
        publishStatus(event.orderId(), "SHIPPED");
    }

    @TransactionalEventListener
    public void on(OrderDeliveredEvent event) {
        publishStatus(event.orderId(), "DELIVERED");
    }

    @TransactionalEventListener
    public void on(ReservationExpiredEvent event) {
        orderWebSocketService.publishToUser(event.customerId(),
                Map.of("orderId", event.orderId(), "status", "RESERVATION_EXPIRED"));
    }

    private void publishStatus(String orderId, String status) {
        orderWebSocketService.publishOrderUpdate(orderId, Map.of("orderId", orderId, "status", status));
    }
}
