package com.example.inventory.infrastructure.persistence.jpa;

import java.math.BigDecimal;
import java.time.Instant;

import com.example.inventory.domain.entities.Payment;
import com.example.inventory.domain.valueobjects.Money;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "payments")
public class PaymentJpaEntity {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "gateway_order_id", nullable = false, unique = true)
    private String gatewayOrderId;

    @Column(name = "amount", nullable = false)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "varchar(255)")
    private Payment.Status status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "next_check_at", nullable = false)
    private Instant nextCheckAt;

    protected PaymentJpaEntity() {
    }

    PaymentJpaEntity(Payment payment) {
        this.id = payment.getId();
        this.orderId = payment.getOrderId();
        this.gatewayOrderId = payment.getGatewayOrderId();
        this.amount = payment.getAmount().amount();
        this.currency = payment.getAmount().currency();
        this.status = payment.getStatus();
        this.createdAt = payment.getCreatedAt();
        this.nextCheckAt = payment.getNextCheckAt();
    }

    Payment toDomain() {
        return Payment.restore(id, orderId, gatewayOrderId, new Money(amount, currency), status, createdAt,
                nextCheckAt);
    }
}
