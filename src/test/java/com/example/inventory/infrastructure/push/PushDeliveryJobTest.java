package com.example.inventory.infrastructure.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;

import com.example.inventory.infrastructure.push.PushSender.Outcome;
import com.example.inventory.infrastructure.push.PushSender.Result;

class PushDeliveryJobTest {

    private final MovableClock clock = new MovableClock();
    private final FakeMessages messages = new FakeMessages();
    private final Deque<Result> answers = new ArrayDeque<>();
    private final List<Long> tried = new ArrayList<>();
    private final PushDeliveryJob job = new PushDeliveryJob(messages, message -> {
        tried.add(message.id());
        return answers.isEmpty() ? Result.of(Outcome.SENT) : answers.pop();
    }, clock);

    @Test
    void everythingThatWaitsIsSent() {
        messages.waiting(1, 2, 3);

        job.deliver();

        assertThat(tried).containsExactly(1L, 2L, 3L);
        assertThat(messages.log).containsExactly("finish 1", "finish 2", "finish 3", "remove outdated");
    }

    @Test
    void aRefusedMessageIsNotTriedAgain() {
        messages.waiting(1, 2);
        answers.add(Result.of(Outcome.REFUSED));

        job.deliver();

        assertThat(messages.log).startsWith("finish 1", "finish 2");
    }

    @Test
    void aPhoneThatIsGoneIsForgotten() {
        messages.waiting(1, 2);
        answers.add(Result.of(Outcome.PHONE_GONE));

        job.deliver();

        assertThat(messages.log).startsWith("forget phone of 1", "finish 2");
    }

    @Test
    void whenTheServiceIsBusyTheRestWaitsToo() {
        messages.waiting(1, 2);
        answers.add(Result.busy(Duration.ZERO));

        job.deliver();
        job.deliver();
        assertThat(tried).containsExactly(1L);

        clock.move(Duration.ofSeconds(10));
        job.deliver();
        assertThat(tried).containsExactly(1L, 2L, 1L);
    }

    @Test
    void thePauseGrowsToAMinuteAndEndsWithTheFirstSuccess() {
        messages.waiting(1);
        assertThat(pauses(6)).containsExactly(10L, 20L, 40L, 60L, 60L, 60L);

        job.deliver();
        messages.waiting(2);

        assertThat(pauses(1)).containsExactly(10L);
    }

    @Test
    void theServiceDecidesHowLongToWaitButNotForever() {
        messages.waiting(1);

        answers.add(Result.busy(Duration.ofSeconds(90)));
        assertThat(secondsUntilNextTry()).isEqualTo(90);

        answers.add(Result.busy(Duration.ofDays(1)));
        assertThat(secondsUntilNextTry()).isEqualTo(600);
    }

    /** Otherwise one message that breaks the sender would hold up all others forever. */
    @Test
    void anUnexpectedErrorCountsAsAFailedAttempt() {
        messages.waiting(1, 2);
        PushDeliveryJob failing = new PushDeliveryJob(messages, message -> {
            throw new IllegalStateException("a bug");
        }, clock);

        failing.deliver();

        assertThat(messages.log).startsWith("retry 1");
    }

    /** The timer starts the next run some seconds later. */
    @Test
    void oneRunDoesNotGoOnForever() {
        messages.waiting(LongStream.rangeClosed(1, 150).toArray());

        job.deliver();
        assertThat(tried).hasSize(100);

        job.deliver();
        assertThat(tried).hasSize(150);
    }

    private List<Long> pauses(int count) {
        List<Long> pauses = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            answers.add(Result.busy(Duration.ZERO));
            pauses.add(secondsUntilNextTry());
        }
        return pauses;
    }

    /** Runs the job once, and then moves the clock to the moment from which it would send again. */
    private long secondsUntilNextTry() {
        job.deliver();
        long seconds = 0;
        while (job.isPaused()) {
            clock.move(Duration.ofSeconds(1));
            seconds++;
        }
        return seconds;
    }

    private static class FakeMessages extends PushMessages {

        private final Deque<WaitingMessage> waiting = new ArrayDeque<>();
        private final List<String> log = new ArrayList<>();

        FakeMessages() {
            super(null);
        }

        void waiting(long... ids) {
            for (long id : ids) {
                waiting.add(new WaitingMessage(id, "login", "phone", "order", PushMessageType.ORDER_SHIPPED,
                        Instant.EPOCH));
            }
        }

        @Override
        public Optional<WaitingMessage> next() {
            return Optional.ofNullable(waiting.peek());
        }

        @Override
        public void finish(WaitingMessage message) {
            waiting.remove(message);
            log.add("finish " + message.id());
        }

        @Override
        public void retryLater(WaitingMessage message) {
            waiting.remove(message);
            waiting.add(message);
            log.add("retry " + message.id());
        }

        @Override
        public void forgetPhone(WaitingMessage message) {
            waiting.remove(message);
            log.add("forget phone of " + message.id());
        }

        @Override
        public void removeOutdated() {
            log.add("remove outdated");
        }
    }

    private static class MovableClock extends Clock {

        private Instant now = Instant.parse("2026-12-26T10:00:00Z");

        void move(Duration time) {
            now = now.plus(time);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
