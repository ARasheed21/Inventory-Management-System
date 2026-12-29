package com.example.inventory.domain.valueobjects;

import java.time.Duration;
import java.time.Instant;

/**
 * One finished try to move money for a payment, such as with one card, and what became of its refund.
 *
 * @param id the gateway's own id, by which a repeated message is recognized
 * @param refundChecks how often the refund was looked for and not found
 * @param nextRefundCheckAt null when there is nothing left to do
 */
public record PaymentTransaction(String id, String paymentId, boolean succeeded, Money amount,
        RefundStatus refundStatus, int refundChecks, Instant nextRefundCheckAt, Instant createdAt) {

    /** Together about a day: 10 minutes, 2 hours and 22 hours. */
    private static final int CHECKS_EVERY_MINUTE = 10;
    private static final int CHECKS_EVERY_TEN_MINUTES = 12;
    private static final int CHECKS_BEFORE_STUCK = CHECKS_EVERY_MINUTE + CHECKS_EVERY_TEN_MINUTES + 22;

    public enum RefundStatus {
        NONE,
        /** The money arrived but paid for nothing, so the customer must get it back. */
        DUE,
        /** The gateway was asked for the refund. Whatever it answered, it must not be asked twice. */
        REQUESTED,
        /** The gateway says that the customer got the money back. */
        REFUNDED,
        /** Did not work for a day. Somebody has to refund it at the payment service. */
        STUCK
    }

    public static PaymentTransaction record(String id, String paymentId, boolean succeeded, Money amount,
            boolean paidForNothing, Instant now) {
        return new PaymentTransaction(id, paymentId, succeeded, amount,
                paidForNothing ? RefundStatus.DUE : RefundStatus.NONE, 0, paidForNothing ? now : null, now);
    }

    /** Must be saved before the gateway is asked, so that not even a crash can lead to a second refund. */
    public PaymentTransaction refundRequested(Instant now) {
        return refundStatus == RefundStatus.DUE
                ? with(RefundStatus.REQUESTED, refundChecks, now.plus(pauseAfter(refundChecks)))
                : this;
    }

    /** The gateway clearly said no, so nothing moved and it can be asked again. */
    public PaymentTransaction refundRefused(Instant now) {
        return refundStatus == RefundStatus.REQUESTED ? checkedInVain(RefundStatus.DUE, now) : this;
    }

    /** The gateway knows of no refund, at least not yet. */
    public PaymentTransaction refundNotSeen(Instant now) {
        return isRefundOpen() ? checkedInVain(refundStatus, now) : this;
    }

    /** The gateway did not answer, which says nothing about the refund. */
    public PaymentTransaction refundCheckPostponed(Instant now) {
        return isRefundOpen() ? with(refundStatus, refundChecks, now.plus(pauseAfter(refundChecks))) : this;
    }

    public PaymentTransaction refunded() {
        return isRefundOpen() ? with(RefundStatus.REFUNDED, refundChecks, null) : this;
    }

    public boolean isRefundOpen() {
        return nextRefundCheckAt != null;
    }

    private PaymentTransaction checkedInVain(RefundStatus status, Instant now) {
        int checks = refundChecks + 1;
        return with(checks >= CHECKS_BEFORE_STUCK ? RefundStatus.STUCK : status, checks,
                now.plus(pauseAfter(refundChecks)));
    }

    private static Duration pauseAfter(int checks) {
        if (checks < CHECKS_EVERY_MINUTE) {
            return Duration.ofMinutes(1);
        }
        if (checks < CHECKS_EVERY_MINUTE + CHECKS_EVERY_TEN_MINUTES) {
            return Duration.ofMinutes(10);
        }
        return checks < CHECKS_BEFORE_STUCK - 1 ? Duration.ofHours(1) : Duration.ofDays(1);
    }

    private PaymentTransaction with(RefundStatus status, int checks, Instant nextCheckAt) {
        return new PaymentTransaction(id, paymentId, succeeded, amount, status, checks, nextCheckAt, createdAt);
    }
}
