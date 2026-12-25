package com.example.inventory.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Checks in the constructor, so a bad secret stops the startup before the web server opens its port. */
@Component
public class JwtSecretGuard {

    static final String DEFAULT_SECRET = "change-me-please";

    public JwtSecretGuard(@Value("${jwt.secret:change-me-please}") String jwtSecret, Environment environment) {
        if (!DevelopmentProfiles.isActive(environment) && (jwtSecret == null || jwtSecret.isBlank()
                || DEFAULT_SECRET.equalsIgnoreCase(jwtSecret.trim()))) {
            throw new IllegalStateException(
                    "Refusing to start: jwt.secret is unset or uses the well-known default, which is only allowed "
                            + "with the dev, local or test profile. Configure a strong JWT_SECRET value.");
        }
    }
}
