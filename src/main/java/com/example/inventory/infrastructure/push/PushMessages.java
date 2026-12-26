package com.example.inventory.infrastructure.push;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.domain.valueobjects.OrderStatus;

/**
 * The messages that wait to be sent, one for each phone. They are written together with the order, so that none is lost
 * and none is sent for a change that was rolled back.
 */
@Component
public class PushMessages {

    /** Orders with the phones on which their customers are logged in. */
    private static final String ORDERS_WITH_PHONES = " FROM orders o JOIN accounts a ON a.username = o.customer_id"
            + " JOIN login_sessions s ON s.account_id = a.external_id JOIN push_devices d ON d.session_id = s.id";

    private static final String NOT_MADE_YET = " NOT EXISTS (SELECT 1 FROM push_messages m"
            + " WHERE m.order_id = o.external_id AND m.type = ? AND m.session_id = d.session_id)";

    /** An order can move on while its message waits. The older message must not replace the newer one. */
    private static final String STILL_TRUE = Arrays.stream(PushMessageType.values())
            .map(type -> "WHEN '" + type.name() + "' THEN '" + type.orderStatus().name() + "'")
            .collect(Collectors.joining(" ", "o.status = CASE m.type ", " END"));

    private final JdbcTemplate jdbc;

    public PushMessages(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void add(String orderId, PushMessageType type, Instant expiresAt) {
        // Locked, so that a logout at the same moment cannot take a phone away from its message and fail the order
        List<String> phones = jdbc.queryForList("SELECT session_id FROM push_devices WHERE session_id IN"
                + " (SELECT d.session_id" + ORDERS_WITH_PHONES
                + " WHERE o.external_id = ? AND s.expires_at > ? AND" + NOT_MADE_YET
                + ") ORDER BY session_id FOR UPDATE", String.class, orderId, now(), type.name());
        jdbc.batchUpdate("INSERT INTO push_messages (session_id, order_id, type, expires_at) VALUES (?, ?, ?, ?)",
                phones.stream().map(phone -> new Object[] { phone, orderId, type.name(), utc(expiresAt) }).toList());
    }

    /** Unpaid orders with at most this much time left, whose customers have a phone that was not told yet. */
    public List<UnpaidOrder> ordersToRemindOf(Duration timeLeft) {
        OffsetDateTime now = now();
        return jdbc.query("SELECT DISTINCT o.external_id, o.reserved_until" + ORDERS_WITH_PHONES
                + " WHERE o.status = ? AND o.reserved_until > ? AND o.reserved_until <= ? AND s.expires_at > ? AND"
                + NOT_MADE_YET + " ORDER BY o.reserved_until",
                (row, number) -> new UnpaidOrder(row.getString(1), instant(row.getObject(2, OffsetDateTime.class))),
                OrderStatus.PENDING.name(), now, now.plus(timeLeft), now, PushMessageType.PAYMENT_REMINDER.name());
    }

    /** The message to send now. One that failed before comes after the others. */
    public Optional<WaitingMessage> next() {
        OffsetDateTime now = now();
        return jdbc.query("SELECT m.id, m.session_id, d.installation_id, m.order_id, m.type, m.expires_at"
                + " FROM push_messages m JOIN push_devices d ON d.session_id = m.session_id"
                + " JOIN login_sessions s ON s.id = m.session_id JOIN orders o ON o.external_id = m.order_id"
                + " WHERE m.finished_at IS NULL AND m.expires_at > ? AND s.expires_at > ? AND " + STILL_TRUE
                + " ORDER BY m.attempts, m.id LIMIT 1",
                (row, number) -> new WaitingMessage(row.getLong(1), row.getString(2), row.getString(3),
                        row.getString(4), PushMessageType.valueOf(row.getString(5)),
                        instant(row.getObject(6, OffsetDateTime.class))),
                now, now).stream().findFirst();
    }

    /** It was sent, or it never can be. */
    public void finish(WaitingMessage message) {
        jdbc.update("UPDATE push_messages SET finished_at = ? WHERE id = ?", now(), message.id());
    }

    public void retryLater(WaitingMessage message) {
        jdbc.update("UPDATE push_messages SET attempts = attempts + 1 WHERE id = ?", message.id());
    }

    /** The app is no longer on this phone. Its other messages go too. */
    public void forgetPhone(WaitingMessage message) {
        jdbc.update("DELETE FROM push_devices WHERE session_id = ? AND installation_id = ?", message.sessionId(),
                message.installationId());
    }

    public void removeOutdated() {
        jdbc.update("DELETE FROM push_messages WHERE expires_at < ?", now());
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    private static OffsetDateTime utc(Instant time) {
        return time.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(OffsetDateTime time) {
        return time.toInstant();
    }

    public record UnpaidOrder(String orderId, Instant reservedUntil) {
    }
}
