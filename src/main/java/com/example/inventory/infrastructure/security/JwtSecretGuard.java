package com.example.inventory.infrastructure.security;


import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class JwtSecretGuard implements SmartLifecycle {

    static final String DEFAULT_SECRET = "change-me-please";

    private final String jwtSecret;
    private final Environment environment;
    private boolean running;

    public JwtSecretGuard(@Value("${jwt.secret:change-me-please}") String jwtSecret, Environment environment) {
        this.jwtSecret = jwtSecret;
        this.environment = environment;
    }

    @Override
    public void start() {
        if (!DevelopmentProfiles.isActive(environment) && (jwtSecret == null || jwtSecret.isBlank()
                || DEFAULT_SECRET.equalsIgnoreCase(jwtSecret.trim()))) {
            throw new IllegalStateException(
                    "Refusing to start: jwt.secret is unset or uses the well-known default, which is only allowed "
                            + "with the dev, local or test profile. Configure a strong JWT_SECRET value.");
        }
        this.running = true;
    }

    @Override
    public void stop() {
        this.running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
