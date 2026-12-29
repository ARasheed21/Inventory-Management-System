package com.example.inventory.infrastructure.persistence.jpa;

import java.math.BigDecimal;
import java.time.Instant;

import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.PaymentTransaction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "payment_transactions")
public class PaymentTransactionJpaEntity {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "payment_id", nullable = false)
    private String paymentId;

    @Column(name = "succeeded", nullable = false)
    private boolean succeeded;

    @Column(name = "amount", nullable = false)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_status", nullable = false, columnDefinition = "varchar(255)")
    private PaymentTransaction.RefundStatus refundStatus;

    @Column(name = "refund_checks", nullable = false)
    private int refundChecks;

    @Column(name = "next_refund_check_at")
    private Instant nextRefundCheckAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PaymentTransactionJpaEntity() {
    }

    PaymentTransactionJpaEntity(PaymentTransaction transaction) {
        this.id = transaction.id();
        this.paymentId = transaction.paymentId();
        this.succeeded = transaction.succeeded();
        this.amount = transaction.amount().amount();
        this.currency = transaction.amount().currency();
        this.refundStatus = transaction.refundStatus();
        this.refundChecks = transaction.refundChecks();
        this.nextRefundCheckAt = transaction.nextRefundCheckAt();
        this.createdAt = transaction.createdAt();
    }

    PaymentTransaction toDomain() {
        return new PaymentTransaction(id, paymentId, succeeded, new Money(amount, currency), refundStatus,
                refundChecks, nextRefundCheckAt, createdAt);
    }
}
