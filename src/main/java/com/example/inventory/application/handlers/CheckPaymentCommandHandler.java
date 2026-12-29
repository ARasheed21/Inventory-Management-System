package com.example.inventory.application.handlers;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.CheckPaymentCommand;
import com.example.inventory.application.commands.ConfirmPaymentCommand;
import com.example.inventory.application.ports.PaymentGateway;
import com.example.inventory.domain.entities.Payment;
import com.example.inventory.domain.repositories.PaymentRepository;

/** Asks the gateway about a payment, in case its message never arrived. */
@Component
public class CheckPaymentCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(CheckPaymentCommandHandler.class);

    private final PaymentRepository paymentRepository;
    private final PaymentGateway gateway;
    private final ConfirmPaymentCommandHandler confirmation;
    private final RetryingTransaction transaction;

    public CheckPaymentCommandHandler(PaymentRepository paymentRepository, PaymentGateway gateway,
            ConfirmPaymentCommandHandler confirmation, RetryingTransaction transaction) {
        this.paymentRepository = paymentRepository;
        this.gateway = gateway;
        this.confirmation = confirmation;
        this.transaction = transaction;
    }

    /** The next check is planned even when this one fails, so that one payment cannot hold up the others. */
    public void handle(CheckPaymentCommand command) {
        Payment payment = paymentRepository.findById(command.paymentId()).orElseThrow();
        try {
            gateway.findTransaction(payment.getGatewayOrderId()).map(ConfirmPaymentCommand::new)
                    .ifPresent(confirmation::handle);
        } catch (RuntimeException ex) {
            if (planNextCheck(payment.getId()) == Payment.Status.ABANDONED) {
                log.error("Gave up on payment {} without an answer. Look it up at the payment service",
                        payment.getId());
            }
            throw ex;
        }
        planNextCheck(payment.getId());
    }

    private Payment.Status planNextCheck(String paymentId) {
        return transaction.execute(() -> {
            Payment payment = paymentRepository.findByIdForUpdate(paymentId).orElseThrow();
            payment.checked(Instant.now());
            paymentRepository.save(payment);
            return payment.getStatus();
        });
    }
}
