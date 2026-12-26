package com.example.inventory.infrastructure.push;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.inventory.infrastructure.push.PushMessages.UnpaidOrder;

/** Reminds customers of an unpaid order shortly before its reservation ends. */
@Component
public class PaymentReminderJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentReminderJob.class);
    private static final Duration TIME_LEFT = Duration.ofMinutes(5);

    private final PushMessages messages;

    public PaymentReminderJob(PushMessages messages) {
        this.messages = messages;
    }

    @Scheduled(fixedDelayString = "${inventory.payment-reminder.fixed-delay:60000}",
            initialDelayString = "${inventory.payment-reminder.initial-delay:0}")
    public void remind() {
        for (UnpaidOrder order : messages.ordersToRemindOf(TIME_LEFT)) {
            try {
                messages.add(order.orderId(), PushMessageType.PAYMENT_REMINDER, order.reservedUntil());
            } catch (RuntimeException ex) {
                // The next run tries again, and the other orders are not held up
                log.warn("Could not prepare a payment reminder", ex);
            }
        }
    }
}
