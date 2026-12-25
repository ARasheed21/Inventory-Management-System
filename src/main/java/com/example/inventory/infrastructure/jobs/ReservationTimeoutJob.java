package com.example.inventory.infrastructure.jobs;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.inventory.application.commands.ExpireReservationsCommand;
import com.example.inventory.application.handlers.ExpireReservationsCommandHandler;
import com.example.inventory.domain.repositories.OrderRepository;

@Component
public class ReservationTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationTimeoutJob.class);
    private static final int BATCH_SIZE = 50;

    private final OrderRepository orderRepository;
    private final ExpireReservationsCommandHandler expireReservationsCommandHandler;

    public ReservationTimeoutJob(OrderRepository orderRepository,
            ExpireReservationsCommandHandler expireReservationsCommandHandler) {
        this.orderRepository = orderRepository;
        this.expireReservationsCommandHandler = expireReservationsCommandHandler;
    }

    /**
     * Works in batches, because one transaction per order is too slow for the 1,000 orders in 5 seconds target.
     * When a batch fails, its orders are tried one by one, so that a broken order cannot hold up the rest.
     */
    @Scheduled(fixedDelayString = "${inventory.reservation-timeout.fixed-delay:60000}",
            initialDelayString = "${inventory.reservation-timeout.initial-delay:0}")
    public void processExpiredReservations() {
        List<String> orderIds = orderRepository.findExpiredPendingOrderIds(Instant.now());
        for (int start = 0; start < orderIds.size(); start += BATCH_SIZE) {
            List<String> batch = orderIds.subList(start, Math.min(start + BATCH_SIZE, orderIds.size()));
            if (!expire(batch)) {
                batch.forEach(orderId -> expire(List.of(orderId)));
            }
        }
    }

    private boolean expire(List<String> orderIds) {
        try {
            expireReservationsCommandHandler.handle(new ExpireReservationsCommand(orderIds));
            return true;
        } catch (RuntimeException ex) {
            if (orderIds.size() > 1) {
                log.warn("Could not expire {} reservations together, trying one by one: {}", orderIds.size(),
                        ex.getMessage());
            } else {
                log.error("Could not expire the reservation of order {}", orderIds.getFirst(), ex);
            }
            return false;
        }
    }
}
