package com.example.inventory.infrastructure.jobs;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.inventory.application.PaymentUnavailableException;
import com.example.inventory.application.commands.CheckPaymentCommand;
import com.example.inventory.application.handlers.CheckPaymentCommandHandler;
import com.example.inventory.domain.repositories.PaymentRepository;

/** Finds payments whose confirmation never reached us. */
@Component
public class PaymentCheckJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentCheckJob.class);
    private static final int BATCH_SIZE = 100;

    private final PaymentRepository paymentRepository;
    private final CheckPaymentCommandHandler checkPaymentCommandHandler;

    public PaymentCheckJob(PaymentRepository paymentRepository,
            CheckPaymentCommandHandler checkPaymentCommandHandler) {
        this.paymentRepository = paymentRepository;
        this.checkPaymentCommandHandler = checkPaymentCommandHandler;
    }

    @Scheduled(fixedDelayString = "${inventory.payment-check.fixed-delay:15000}",
            initialDelayString = "${inventory.payment-check.initial-delay:0}")
    public void checkOpenPayments() {
        for (String paymentId : paymentRepository.findIdsToCheck(Instant.now(), BATCH_SIZE)) {
            try {
                checkPaymentCommandHandler.handle(new CheckPaymentCommand(paymentId));
            } catch (PaymentUnavailableException ex) {
                // The others would most likely wait for nothing too. The next run goes on with them
                log.warn("Could not ask about payment {}: {}", paymentId, ex.getMessage());
                return;
            } catch (RuntimeException ex) {
                log.error("Could not check payment {}", paymentId, ex);
            }
        }
    }
}
