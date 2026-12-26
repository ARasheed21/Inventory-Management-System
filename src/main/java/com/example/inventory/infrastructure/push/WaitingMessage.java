package com.example.inventory.infrastructure.push;

import java.time.Instant;

/** One message for one phone. */
public record WaitingMessage(long id, String sessionId, String installationId, String orderId, PushMessageType type,
        Instant expiresAt) {
}
