package com.example.inventory.domain.repositories;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.example.inventory.domain.entities.Payment;
import com.example.inventory.domain.valueobjects.PaymentTransaction;

public interface PaymentRepository {

    void save(Payment payment);

    Optional<Payment> findById(String id);

    /** Locks the payment until the transaction ends, so that it is only changed by one at a time. */
    Optional<Payment> findByIdForUpdate(String id);

    /** Like {@link #findByIdForUpdate}, by the gateway's own order id. */
    Optional<Payment> findByGatewayOrderIdForUpdate(String gatewayOrderId);

    /** Started payments whose next check is due, the longest waiting first. */
    List<String> findIdsToCheck(Instant now, int limit);

    /** Payments of an order that were started and have no result yet, the oldest first. */
    List<String> findOpenIds(String orderId);

    void saveTransaction(PaymentTransaction transaction);

    Optional<PaymentTransaction> findTransaction(String id);

    /** Locks the transaction with the gateway until our own transaction ends. */
    Optional<PaymentTransaction> findTransactionForUpdate(String id);

    /** Transactions whose refund has a next step due, the longest waiting first. */
    List<String> findTransactionIdsToRefund(Instant now, int limit);

    /** Every time that a customer started to pay for the order, the oldest first. */
    List<Payment> findByOrderId(String orderId);

    /** What happened in these payments, the oldest first. */
    List<PaymentTransaction> findTransactionsOfOrder(String orderId);
}
