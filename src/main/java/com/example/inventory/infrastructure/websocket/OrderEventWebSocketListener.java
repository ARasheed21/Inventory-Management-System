package com.example.inventory.infrastructure.websocket;

import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.example.inventory.domain.events.OrderCancelledEvent;
import com.example.inventory.domain.events.OrderCreatedEvent;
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

    /** Only for the staff: whoever placed it knows, and nobody can follow an order before it exists. */
    @TransactionalEventListener
    public void on(OrderCreatedEvent event) {
        orderWebSocketService.publishToStaff(status(event.orderId(), "PENDING"));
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
                status(event.orderId(), "RESERVATION_EXPIRED"));
        orderWebSocketService.publishToStaff(status(event.orderId(), "CANCELLED"));
    }

    private void publishStatus(String orderId, String status) {
        orderWebSocketService.publishOrderUpdate(orderId, status(orderId, status));
    }

    private static Map<String, String> status(String orderId, String status) {
        return Map.of("orderId", orderId, "status", status);
    }
}
