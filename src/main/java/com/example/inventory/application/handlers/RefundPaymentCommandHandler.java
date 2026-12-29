package com.example.inventory.application.handlers;

import java.time.Instant;
import java.util.function.UnaryOperator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.example.inventory.application.PaymentUnavailableException;
import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.RefundPaymentCommand;
import com.example.inventory.application.ports.PaymentGateway;
import com.example.inventory.application.ports.PaymentGateway.RefundLookup;
import com.example.inventory.domain.repositories.PaymentRepository;
import com.example.inventory.domain.valueobjects.PaymentTransaction;
import com.example.inventory.domain.valueobjects.PaymentTransaction.RefundStatus;

/**
 * Gives money back that paid for nothing. The gateway is always asked first whether that has happened already. A refund
 * is requested again only after a clear refusal, never when it is unknown what became of it.
 */
@Component
public class RefundPaymentCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(RefundPaymentCommandHandler.class);

    private final PaymentRepository paymentRepository;
    private final PaymentGateway gateway;
    private final RetryingTransaction transaction;

    public RefundPaymentCommandHandler(PaymentRepository paymentRepository, PaymentGateway gateway,
            RetryingTransaction transaction) {
        this.paymentRepository = paymentRepository;
        this.gateway = gateway;
        this.transaction = transaction;
    }

    public void handle(RefundPaymentCommand command) {
        String id = command.transactionId();
        PaymentTransaction paid = paymentRepository.findTransaction(id).orElseThrow();
        if (!paid.isRefundOpen()) {
            return;
        }
        RefundLookup found = lookUp(id);
        if (found == RefundLookup.REFUNDED) {
            change(id, PaymentTransaction::refunded);
            log.info("Transaction {} of payment {} was refunded", id, paid.paymentId());
        } else if (found == RefundLookup.UNKNOWN_TRANSACTION || paid.refundStatus() != RefundStatus.DUE) {
            change(id, known -> known.refundNotSeen(Instant.now()));
        } else if (claim(id) && !gateway.refund(id, paid.amount())) {
            change(id, known -> known.refundRefused(Instant.now()));
        }
    }

    private RefundLookup lookUp(String id) {
        try {
            return gateway.lookUpRefund(id);
        } catch (PaymentUnavailableException ex) {
            change(id, known -> known.refundCheckPostponed(Instant.now()));
            throw ex;
        }
    }

    /** False when someone else was faster. */
    private boolean claim(String id) {
        return transaction.execute(() -> {
            PaymentTransaction known = paymentRepository.findTransactionForUpdate(id).orElseThrow();
            if (known.refundStatus() != RefundStatus.DUE) {
                return false;
            }
            paymentRepository.saveTransaction(known.refundRequested(Instant.now()));
            return true;
        });
    }

    private void change(String id, UnaryOperator<PaymentTransaction> change) {
        boolean gotStuck = transaction.execute(() -> {
            PaymentTransaction known = paymentRepository.findTransactionForUpdate(id).orElseThrow();
            PaymentTransaction changed = change.apply(known);
            paymentRepository.saveTransaction(changed);
            return changed.refundStatus() == RefundStatus.STUCK && known.refundStatus() != RefundStatus.STUCK;
        });
        if (gotStuck) {
            log.error("Transaction {} could not be refunded for a day. Refund it at the payment service", id);
        }
    }
}
