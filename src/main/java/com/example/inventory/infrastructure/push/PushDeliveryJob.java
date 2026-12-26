package com.example.inventory.infrastructure.push;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.inventory.infrastructure.push.PushSender.Result;

/**
 * Sends the waiting messages one by one, outside of any transaction. Each one is read just before it is sent, so that
 * a logout or a newer message still counts. After a crash a message can be sent twice, and the phone shows it once.
 */
@Component
public class PushDeliveryJob {

    private static final Logger log = LoggerFactory.getLogger(PushDeliveryJob.class);
    private static final int BATCH_SIZE = 100;
    private static final Duration FIRST_PAUSE = Duration.ofSeconds(10);
    private static final Duration LONGEST_PAUSE = Duration.ofMinutes(1);
    private static final Duration LONGEST_REQUESTED_PAUSE = Duration.ofMinutes(10);

    private final PushMessages messages;
    private final PushSender sender;
    private final Clock clock;

    private Duration nextPause = FIRST_PAUSE;
    private Instant pausedUntil = Instant.MIN;

    @Autowired
    public PushDeliveryJob(PushMessages messages, PushSender sender) {
        this(messages, sender, Clock.systemUTC());
    }

    PushDeliveryJob(PushMessages messages, PushSender sender, Clock clock) {
        this.messages = messages;
        this.sender = sender;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${inventory.push-delivery.fixed-delay:5000}",
            initialDelayString = "${inventory.push-delivery.initial-delay:0}")
    public void deliver() {
        for (int count = 0; count < BATCH_SIZE && !isPaused(); count++) {
            Optional<WaitingMessage> next = messages.next();
            if (next.isEmpty()) {
                break;
            }
            deliver(next.get());
        }
        messages.removeOutdated();
    }

    boolean isPaused() {
        return clock.instant().isBefore(pausedUntil);
    }

    private void deliver(WaitingMessage message) {
        Result result = send(message);
        switch (result.outcome()) {
            case SENT, REFUSED -> messages.finish(message);
            case PHONE_GONE -> messages.forgetPhone(message);
            case BUSY -> {
                messages.retryLater(message);
                pause(result.pause());
                return;
            }
        }
        nextPause = FIRST_PAUSE;
    }

    private Result send(WaitingMessage message) {
        try {
            return sender.send(message);
        } catch (RuntimeException ex) {
            // Counted as a failed attempt, so that this message goes behind the others
            log.error("Could not send a push message of type {}", message.type(), ex);
            return Result.busy(Duration.ZERO);
        }
    }

    /** The service has trouble with every message, so all of them wait. */
    private void pause(Duration requested) {
        Duration allowed = min(requested, LONGEST_REQUESTED_PAUSE);
        Duration pause = allowed.compareTo(nextPause) > 0 ? allowed : nextPause;
        pausedUntil = clock.instant().plus(pause);
        nextPause = min(nextPause.multipliedBy(2), LONGEST_PAUSE);
        log.warn("Push messages wait for {} seconds", pause.toSeconds());
    }

    private static Duration min(Duration one, Duration other) {
        return one.compareTo(other) < 0 ? one : other;
    }
}
