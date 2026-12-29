package com.example.inventory.infrastructure.security;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * The one definition of "this is a development machine". Shortcuts that would be dangerous on a real
 * server are tied to it, and anything else, including no profile at all, counts as a real server.
 */
public final class DevelopmentProfiles {

    static final String EXPRESSION = "(dev | local | test) & !prod & !production";

    private DevelopmentProfiles() {
    }

    public static boolean isActive(Environment environment) {
        return environment.acceptsProfiles(Profiles.of(EXPRESSION));
    }
}
