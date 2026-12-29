package com.example.inventory.application.ports;

import java.time.Instant;
import java.util.Optional;

import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.domain.valueobjects.Money;

/**
 * The service that takes the customer's money. Calls can take seconds, so make them outside of any transaction.
 * They fail with {@link com.example.inventory.application.PaymentUnavailableException} when it does not answer.
 */
public interface PaymentGateway {

    /** False when no real money moves, so that developers can pay by saying so. */
    boolean takesRealPayments();

    /** Fails with IllegalStateException when this order can never be paid here. */
    StartedPayment start(PaymentRequest request);

    /** The latest finished try to pay, if there was any. */
    Optional<GatewayTransaction> findTransaction(String gatewayOrderId);

    /** Whether the whole amount of this transaction went back to the customer. */
    boolean isRefunded(String transactionId);

    /**
     * Asks for the whole amount of a transaction to go back to the customer. Never ask twice when it is unknown what
     * became of the first time.
     *
     * @return false when it was clearly refused, so that nothing moved. True only means that it was accepted, see
     *         {@link #isRefunded}
     */
    boolean refund(String transactionId, Money amount);

    /**
     * @param reference our own id for this payment
     * @param expiresAt when the customer should no longer be able to pay
     */
    record PaymentRequest(String reference, Money amount, Address address, String email, Instant expiresAt) {
    }

    /** The keys are what the app opens the checkout screen with. */
    record StartedPayment(String provider, String gatewayOrderId, String publicKey, String clientSecret) {
    }

    /**
     * @param offeredMethod whether it used a payment method that we offer
     */
    record GatewayTransaction(String id, String gatewayOrderId, boolean succeeded, Money amount,
            boolean offeredMethod) {
    }
}
