package com.example.inventory.infrastructure.persistence.jpa;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One login on one device, and the refresh token that continues it. */
@Entity
@Table(name = "login_sessions")
public class LoginSessionJpaEntity {

    @Id
    private String id;

    @Column(name = "account_id", nullable = false)
    private String accountId;

    @Column(name = "current_token_id", nullable = false)
    private String currentTokenId;

    @Column(name = "previous_token_id")
    private String previousTokenId;

    @Column(name = "rotated_at", nullable = false)
    private Instant rotatedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected LoginSessionJpaEntity() {
    }

    public LoginSessionJpaEntity(String id, String accountId, String tokenId, Instant now, Instant expiresAt) {
        this.id = id;
        this.accountId = accountId;
        this.currentTokenId = tokenId;
        this.rotatedAt = now;
        this.expiresAt = expiresAt;
    }

    public void rotate(String newTokenId, Instant now, Instant newExpiresAt) {
        this.previousTokenId = this.currentTokenId;
        this.currentTokenId = newTokenId;
        this.rotatedAt = now;
        this.expiresAt = newExpiresAt;
    }

    public String getId() {
        return id;
    }

    public String getAccountId() {
        return accountId;
    }

    public String getCurrentTokenId() {
        return currentTokenId;
    }

    public String getPreviousTokenId() {
        return previousTokenId;
    }

    public Instant getRotatedAt() {
        return rotatedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
