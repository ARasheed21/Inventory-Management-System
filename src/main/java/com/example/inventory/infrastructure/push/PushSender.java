package com.example.inventory.infrastructure.push;

import java.time.Duration;

/** Hands one message to the service that brings it to the phone. */
public interface PushSender {

    Result send(WaitingMessage message);

    enum Outcome {
        SENT,
        /** This message can never be sent. */
        REFUSED,
        /** The app is no longer on this phone. */
        PHONE_GONE,
        /** The service cannot take messages now. */
        BUSY
    }

    /** The pause is how long a busy service asked for, or zero. */
    record Result(Outcome outcome, Duration pause) {

        static Result of(Outcome outcome) {
            return new Result(outcome, Duration.ZERO);
        }

        static Result busy(Duration pause) {
            return new Result(Outcome.BUSY, pause);
        }
    }
}
