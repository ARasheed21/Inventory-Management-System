package com.example.inventory.infrastructure.push;

import com.example.inventory.domain.valueobjects.OrderStatus;

/** What customers are told. The names are part of the contract, see contracts/push/notifications.md. */
public enum PushMessageType {
    PAYMENT_REMINDER(OrderStatus.PENDING, "Your order is waiting for payment", "Pay soon to keep your items."),
    ORDER_SHIPPED(OrderStatus.SHIPPED, "Your order is on its way", "Tap to see the order."),
    ORDER_DELIVERED(OrderStatus.DELIVERED, "Your order was delivered", "Tap to see the order.");

    private final OrderStatus orderStatus;
    private final String title;
    private final String text;

    PushMessageType(OrderStatus orderStatus, String title, String text) {
        this.orderStatus = orderStatus;
        this.title = title;
        this.text = text;
    }

    /** The message is only true while the order has this status. */
    public OrderStatus orderStatus() {
        return orderStatus;
    }

    public String title() {
        return title;
    }

    public String text() {
        return text;
    }
}
