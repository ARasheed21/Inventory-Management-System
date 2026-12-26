package com.example.inventory.infrastructure.push;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.example.inventory.application.ports.PushDevices;

@Component
public class DatabasePushDevices implements PushDevices {

    private final JdbcTemplate jdbc;

    public DatabasePushDevices(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean register(String sessionId, String installationId) {
        // Locked, so that a logout at the same moment comes before or after, not in between
        if (jdbc.queryForList("SELECT id FROM login_sessions WHERE id = ? FOR UPDATE", String.class, sessionId)
                .isEmpty()) {
            return false;
        }
        jdbc.update("DELETE FROM push_devices WHERE installation_id = ? AND session_id <> ?", installationId,
                sessionId);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        try {
            if (jdbc.update("UPDATE push_devices SET installation_id = ?, updated_at = ? WHERE session_id = ?",
                    installationId, now, sessionId) == 0) {
                jdbc.update("INSERT INTO push_devices (session_id, installation_id, updated_at) VALUES (?, ?, ?)",
                        sessionId, installationId, now);
            }
        } catch (DuplicateKeyException ex) {
            // RetryingTransaction starts again and then sees the other login
            throw new ConcurrencyFailureException("Another login registered this phone at the same time", ex);
        }
        return true;
    }

    @Override
    public void remove(String sessionId) {
        jdbc.update("DELETE FROM push_devices WHERE session_id = ?", sessionId);
    }
}
