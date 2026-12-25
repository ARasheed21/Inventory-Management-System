package com.example.inventory.infrastructure.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.infrastructure.persistence.jpa.LoginSessionJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.LoginSessionJpaEntityRepository;
import com.example.inventory.web.dto.AuthResponse;

/**
 * Keeps one session per login. A refresh token works once. When an old one comes back, someone may have copied it, so
 * the session ends for whoever holds a token of it.
 */
@Component
public class LoginSessions {

    /** Long enough to repeat a refresh whose answer got lost, or to refresh twice at once. */
    static final Duration REPEAT_ALLOWED = Duration.ofSeconds(30);

    private static final Logger log = LoggerFactory.getLogger(LoginSessions.class);

    private final LoginSessionJpaEntityRepository sessions;
    private final UserRegistry userRegistry;
    private final JwtService jwtService;

    public LoginSessions(LoginSessionJpaEntityRepository sessions, UserRegistry userRegistry, JwtService jwtService) {
        this.sessions = sessions;
        this.userRegistry = userRegistry;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse start(UserRegistry.RegisteredUser user) {
        Instant now = Instant.now();
        sessions.deleteExpired(user.id(), now);
        LoginSessionJpaEntity session = sessions.save(new LoginSessionJpaEntity(newId(), user.id(), newId(), now,
                now.plus(jwtService.refreshTokenLifetime())));
        return tokens(user, session);
    }

    /** Empty when the token does not continue a session, for whatever reason. */
    @Transactional
    public Optional<AuthResponse> refresh(String refreshToken) {
        Jwt token = decode(refreshToken).orElse(null);
        if (token == null) {
            return Optional.empty();
        }
        // The username may have been deleted and registered again: the token belongs to the old account.
        UserRegistry.RegisteredUser user = userRegistry.findByUsername(token.getSubject())
                .filter(found -> found.id().equals(token.getClaimAsString("userId")))
                .orElse(null);
        LoginSessionJpaEntity session = sessions.findByIdForUpdate(token.getClaimAsString(JwtService.SESSION_CLAIM))
                .orElse(null);
        Instant now = Instant.now();
        if (user == null || session == null || !session.getExpiresAt().isAfter(now)) {
            return Optional.empty();
        }

        if (session.getCurrentTokenId().equals(token.getId())) {
            session.rotate(newId(), now, now.plus(jwtService.refreshTokenLifetime()));
        } else if (!mayRepeat(session, token, now)) {
            log.warn("An old refresh token of {} was used again; its session is ended", user.username());
            sessions.end(session.getId());
            return Optional.empty();
        }
        // A repeated refresh gets the current token once more, so both answers keep working
        return Optional.of(tokens(user, session));
    }

    /** Any valid refresh token of the session will do, also one that was already used. */
    @Transactional
    public void end(String refreshToken) {
        decode(refreshToken).ifPresent(token -> sessions.end(token.getClaimAsString(JwtService.SESSION_CLAIM)));
    }

    private static boolean mayRepeat(LoginSessionJpaEntity session, Jwt token, Instant now) {
        return token.getId().equals(session.getPreviousTokenId())
                && now.isBefore(session.getRotatedAt().plus(REPEAT_ALLOWED));
    }

    private AuthResponse tokens(UserRegistry.RegisteredUser user, LoginSessionJpaEntity session) {
        return jwtService.generateTokens(user, session.getId(), session.getCurrentTokenId());
    }

    /** Empty for anything that is not a valid refresh token, and for those from before there were sessions. */
    private Optional<Jwt> decode(String refreshToken) {
        try {
            return Optional.of(jwtService.decodeRefreshToken(refreshToken))
                    .filter(token -> token.getId() != null && token.hasClaim(JwtService.SESSION_CLAIM));
        } catch (JwtException ex) {
            return Optional.empty();
        }
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
