package com.example.inventory.domain.entities;

import java.time.Duration;
import java.time.Instant;

import com.example.inventory.domain.valueobjects.Money;

/** One time that a customer started to pay for an order. An order can have several. */
public class Payment {

    /** How much longer an order keeps its units while a payment is in progress, for example at the customer's bank. */
    public static final Duration EXTRA_TIME = Duration.ofMinutes(3);

    private static final Duration CHECKED_FOR = Duration.ofHours(24);

    private final String id;
    private final String orderId;
    private final String gatewayOrderId;
    private final Money amount;
    private final Instant createdAt;
    private Status status;
    private Instant nextCheckAt;

    private Payment(String id, String orderId, String gatewayOrderId, Money amount, Status status, Instant createdAt,
            Instant nextCheckAt) {
        this.id = id;
        this.orderId = orderId;
        this.gatewayOrderId = gatewayOrderId;
        this.amount = amount;
        this.status = status;
        this.createdAt = createdAt;
        this.nextCheckAt = nextCheckAt;
    }

    /** The gateway's own order id is what its messages are matched on. */
    public static Payment start(String id, String orderId, String gatewayOrderId, Money amount, Instant now) {
        return new Payment(id, orderId, gatewayOrderId, amount, Status.STARTED, now, now.plus(pauseAtAge(Duration.ZERO)));
    }

    public static Payment restore(String id, String orderId, String gatewayOrderId, Money amount, Status status,
            Instant createdAt, Instant nextCheckAt) {
        return new Payment(id, orderId, gatewayOrderId, amount, status, createdAt, nextCheckAt);
    }

    /** Money arrived. That can happen long after anyone expected it. */
    public void succeed() {
        this.status = Status.SUCCEEDED;
    }

    /** The gateway was asked. Decides when to ask again, or that it is time to stop. */
    public void checked(Instant now) {
        if (status != Status.STARTED) {
            return;
        }
        Duration age = Duration.between(createdAt, now);
        if (age.compareTo(CHECKED_FOR) >= 0) {
            this.status = Status.ABANDONED;
        } else {
            this.nextCheckAt = now.plus(pauseAtAge(age));
        }
    }

    private static Duration pauseAtAge(Duration age) {
        if (age.compareTo(Duration.ofMinutes(20)) < 0) {
            return Duration.ofMinutes(1);
        }
        return age.compareTo(Duration.ofHours(2)) < 0 ? Duration.ofMinutes(10) : Duration.ofHours(1);
    }

    public String getId() {
        return id;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getGatewayOrderId() {
        return gatewayOrderId;
    }

    public Money getAmount() {
        return amount;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getNextCheckAt() {
        return nextCheckAt;
    }

    public enum Status {
        STARTED,
        SUCCEEDED,
        /** No money arrived within a day. */
        ABANDONED
    }
}
