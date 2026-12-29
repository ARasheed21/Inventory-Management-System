package com.example.inventory.infrastructure.jobs;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.inventory.application.PaymentUnavailableException;
import com.example.inventory.application.commands.RefundPaymentCommand;
import com.example.inventory.application.handlers.RefundPaymentCommandHandler;
import com.example.inventory.application.ports.PaymentGateway;
import com.example.inventory.domain.repositories.PaymentRepository;

/** Refunds money that paid for nothing, and checks that it arrived. */
@Component
public class RefundJob {

    private static final Logger log = LoggerFactory.getLogger(RefundJob.class);
    private static final int BATCH_SIZE = 100;

    private final PaymentRepository paymentRepository;
    private final PaymentGateway gateway;
    private final RefundPaymentCommandHandler refundPaymentCommandHandler;

    public RefundJob(PaymentRepository paymentRepository, PaymentGateway gateway,
            RefundPaymentCommandHandler refundPaymentCommandHandler) {
        this.paymentRepository = paymentRepository;
        this.gateway = gateway;
        this.refundPaymentCommandHandler = refundPaymentCommandHandler;
    }

    @Scheduled(fixedDelayString = "${inventory.refund.fixed-delay:15000}",
            initialDelayString = "${inventory.refund.initial-delay:0}")
    public void refundWhatPaidForNothing() {
        if (!gateway.takesRealPayments()) {
            // A development machine that had keys before keeps its refunds until it has them again
            return;
        }
        for (String id : paymentRepository.findTransactionIdsToRefund(Instant.now(), BATCH_SIZE)) {
            try {
                refundPaymentCommandHandler.handle(new RefundPaymentCommand(id));
            } catch (PaymentUnavailableException ex) {
                // The others would most likely wait for nothing too. The next run goes on with them
                log.warn("Could not refund transaction {} now: {}", id, ex.getMessage());
                return;
            } catch (RuntimeException ex) {
                log.error("Could not refund transaction {}", id, ex);
            }
        }
    }
}
