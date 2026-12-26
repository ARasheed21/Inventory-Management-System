package com.example.inventory.infrastructure.push;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** For machines without a key for Firebase. */
class LoggingPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingPushSender.class);

    @Override
    public Result send(WaitingMessage message) {
        log.info("Would send a push message: {}", message.type().title());
        return Result.of(Outcome.SENT);
    }
}
