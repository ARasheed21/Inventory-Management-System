package com.example.inventory.infrastructure.security;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Component;

import com.example.inventory.web.dto.AuthResponse;

@Component
public class JwtService {

    static final String SESSION_CLAIM = "sid";

    private final JwtEncoder jwtEncoder;
    private final JwtDecoder refreshTokenDecoder;
    private final long accessTokenExpirationSeconds;
    private final long refreshTokenExpirationSeconds;
    private final JwsHeader jwsHeader;

    public JwtService(JwtEncoder jwtEncoder,
            @Qualifier("refreshTokenDecoder") JwtDecoder refreshTokenDecoder,
            @Value("${jwt.access-token-expiration-seconds}") long accessTokenExpirationSeconds,
            @Value("${jwt.refresh-token-expiration-seconds}") long refreshTokenExpirationSeconds,
            @Value("${jwt.use-rs256:false}") boolean useRs256) {
        this.jwtEncoder = jwtEncoder;
        this.refreshTokenDecoder = refreshTokenDecoder;
        this.accessTokenExpirationSeconds = accessTokenExpirationSeconds;
        this.refreshTokenExpirationSeconds = refreshTokenExpirationSeconds;
        this.jwsHeader = useRs256
                ? JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build()
                : JwsHeader.with(MacAlgorithm.HS256).build();
    }

    /** Both tokens name their login session, and the refresh token also itself. */
    AuthResponse generateTokens(UserRegistry.RegisteredUser user, String sessionId, String refreshTokenId) {
        Instant now = Instant.now();
        List<String> roles = user.roles().stream()
                .map(role -> role.startsWith("ROLE_") ? role : "ROLE_" + role)
                .toList();
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(jwsHeader, JwtClaimsSet.builder()
                .subject(user.username())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(accessTokenExpirationSeconds))
                .claim(SESSION_CLAIM, sessionId)
                .claim("userId", user.id())
                .claim("email", user.email())
                .claim("roles", roles)
                .claim(TokenTypeValidator.CLAIM, TokenTypeValidator.ACCESS)
                .build())).getTokenValue();

        String refreshToken = jwtEncoder.encode(JwtEncoderParameters.from(jwsHeader, JwtClaimsSet.builder()
                .subject(user.username())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(refreshTokenExpirationSeconds))
                .id(refreshTokenId)
                .claim(SESSION_CLAIM, sessionId)
                .claim("userId", user.id())
                .claim(TokenTypeValidator.CLAIM, TokenTypeValidator.REFRESH)
                .build())).getTokenValue();

        return new AuthResponse(accessToken, refreshToken, accessTokenExpirationSeconds);
    }

    Duration refreshTokenLifetime() {
        return Duration.ofSeconds(refreshTokenExpirationSeconds);
    }

    /** Fails with a JwtException for anything but a valid, unexpired refresh token. */
    public Jwt decodeRefreshToken(String token) {
        return refreshTokenDecoder.decode(token);
    }
}
