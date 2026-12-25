package com.example.inventory.infrastructure.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class TokenTypeValidatorTest {

    private final TokenTypeValidator accessOnly = new TokenTypeValidator("access");

    @Test
    void acceptsTheExpectedType() {
        assertFalse(accessOnly.validate(token().claim("type", "access").build()).hasErrors());
    }

    @Test
    void refusesAnotherType() {
        assertTrue(accessOnly.validate(token().claim("type", "refresh").build()).hasErrors());
    }

    @Test
    void refusesATokenWithoutAType() {
        assertTrue(accessOnly.validate(token().build()).hasErrors());
    }

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("token").header("alg", "none").subject("customer");
    }
}
