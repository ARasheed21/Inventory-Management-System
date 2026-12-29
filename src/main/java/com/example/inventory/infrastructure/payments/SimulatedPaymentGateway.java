package com.example.inventory.infrastructure.payments;

import java.util.Optional;

import com.example.inventory.application.ports.PaymentGateway;
import com.example.inventory.domain.valueobjects.Money;

/** For development machines without keys. Orders are then paid with POST /orders/{id}/payment. */
public class SimulatedPaymentGateway implements PaymentGateway {

    static final String PROVIDER = "SIMULATED";

    @Override
    public boolean takesRealPayments() {
        return false;
    }

    @Override
    public StartedPayment start(PaymentRequest request) {
        return new StartedPayment(PROVIDER, "simulated-" + request.reference(), "simulated", "simulated");
    }

    @Override
    public Optional<GatewayTransaction> findTransaction(String gatewayOrderId) {
        return Optional.empty();
    }

    @Override
    public RefundLookup lookUpRefund(String transactionId) {
        throw new IllegalStateException("Simulated payments move no money");
    }

    @Override
    public boolean refund(String transactionId, Money amount) {
        throw new IllegalStateException("Simulated payments move no money");
    }
}
