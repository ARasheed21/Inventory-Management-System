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
}
