package com.example.inventory.domain.valueobjects;

import java.time.Instant;

/**
 * One finished try to move money for a payment, such as with one card.
 *
 * @param id the gateway's own id, by which a repeated message is recognized
 */
public record PaymentTransaction(String id, String paymentId, boolean succeeded, Money amount,
        RefundStatus refundStatus, Instant createdAt) {

    public enum RefundStatus {
        NONE,
        /** The money arrived but paid for nothing, so the customer must get it back. */
        DUE
    }
}
