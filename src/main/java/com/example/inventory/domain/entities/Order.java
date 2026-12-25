package com.example.inventory.domain.entities;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import com.example.inventory.domain.events.DomainEvent;
import com.example.inventory.domain.events.OrderCancelledEvent;
import com.example.inventory.domain.events.OrderCreatedEvent;
import com.example.inventory.domain.events.OrderDeliveredEvent;
import com.example.inventory.domain.events.OrderPaidEvent;
import com.example.inventory.domain.events.OrderShippedEvent;
import com.example.inventory.domain.events.ReservationExpiredEvent;
import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.OrderStatus;

public class Order {
    private final String id;
    private final String customerId;
    private final List<OrderItem> items;
    private final Address shippingAddress;
    private OrderStatus status;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant reservedUntil;
    private long version;
    private final List<DomainEvent> domainEvents = new ArrayList<>();

    public Order(String id, String customerId, List<OrderItem> items, Address shippingAddress) {
        this(id, customerId, items, shippingAddress, Instant.now());
    }

    public Order(String id, String customerId, List<OrderItem> items, Address shippingAddress, Instant createdAt) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Order id is required");
        }
        if (customerId == null || customerId.isBlank()) {
            throw new IllegalArgumentException("Customer id is required");
        }
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("At least one order item is required");
        }
        if (shippingAddress == null) {
            throw new IllegalArgumentException("Shipping address is required");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("Created at is required");
        }
        this.id = id;
        this.customerId = customerId;
        this.items = new ArrayList<>(items);
        this.shippingAddress = shippingAddress;
        this.status = OrderStatus.PENDING;
        this.createdAt = createdAt;
        this.updatedAt = this.createdAt;
        this.reservedUntil = this.createdAt.plusSeconds(15 * 60);
        this.domainEvents.add(new OrderCreatedEvent(id, customerId, this.createdAt));
    }

    public static Order create(String customerId, List<OrderItem> items, Address shippingAddress) {
        if (items != null && items.stream().map(item -> item.unitPrice().currency()).distinct().count() > 1) {
            throw new IllegalArgumentException("All items of an order must have the same currency");
        }
        return new Order(UUID.randomUUID().toString(), customerId, items, shippingAddress);
    }

    /** Rebuilds a stored order. Nothing has happened to it, so it raises no events. */
    public static Order restore(String id, String customerId, List<OrderItem> items, Address shippingAddress,
            OrderStatus status, Instant createdAt, Instant updatedAt, Instant reservedUntil, long version) {
        Order order = new Order(id, customerId, items, shippingAddress, createdAt);
        order.status = status;
        order.updatedAt = updatedAt;
        order.reservedUntil = reservedUntil;
        order.version = version;
        order.clearDomainEvents();
        return order;
    }

    public void pay() {
        markPaid();
    }

    public void markPaid() {
        ensureTransition(OrderStatus.PAID);
        this.status = OrderStatus.PAID;
        this.updatedAt = Instant.now();
        this.domainEvents.add(new OrderPaidEvent(id, this.updatedAt));
    }

    public void ship() {
        ensureTransition(OrderStatus.SHIPPED);
        this.status = OrderStatus.SHIPPED;
        this.updatedAt = Instant.now();
        this.domainEvents.add(new OrderShippedEvent(id, this.updatedAt));
    }

    public void deliver() {
        ensureTransition(OrderStatus.DELIVERED);
        this.status = OrderStatus.DELIVERED;
        this.updatedAt = Instant.now();
        this.domainEvents.add(new OrderDeliveredEvent(id, this.updatedAt));
    }

    public void cancel() {
        ensureTransition(OrderStatus.CANCELLED);
        this.status = OrderStatus.CANCELLED;
        this.updatedAt = Instant.now();
        this.domainEvents.add(new OrderCancelledEvent(id, this.updatedAt));
    }

    public void expireReservation() {
        if (this.status != OrderStatus.PENDING) {
            throw new IllegalStateException("Reservation can only expire while pending");
        }
        this.status = OrderStatus.CANCELLED;
        this.updatedAt = Instant.now();
        this.domainEvents.add(new ReservationExpiredEvent(id, customerId, this.updatedAt));
    }

    public BigDecimal getTotalAmount() {
        return items.stream()
                .map(item -> item.unitPrice().amount().multiply(BigDecimal.valueOf(item.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** All items have the same one, see {@link #create}. */
    public String getCurrency() {
        return items.getFirst().unitPrice().currency();
    }

    public boolean isReservationExpired(Instant now) {
        return this.status == OrderStatus.PENDING && now.isAfter(this.reservedUntil);
    }

    private void ensureTransition(OrderStatus target) {
        if (!this.status.canTransitionTo(target)) {
            throw new IllegalStateException("cannot transition from " + this.status + " to " + target);
        }
    }

    public String getId() {
        return id;
    }

    public String getCustomerId() {
        return customerId;
    }

    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public Address getShippingAddress() {
        return shippingAddress;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getReservedUntil() {
        return reservedUntil;
    }

    /** The version this order was read with. Saving fails when the stored order has moved on. */
    public long getVersion() {
        return version;
    }

    public List<DomainEvent> getDomainEvents() {
        return Collections.unmodifiableList(domainEvents);
    }

    public void clearDomainEvents() {
        domainEvents.clear();
    }
}
