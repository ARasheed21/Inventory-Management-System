package com.example.inventory.infrastructure.security;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/** Accepts only tokens whose {@code type} claim matches; a token without the claim is refused. */
public class TokenTypeValidator implements OAuth2TokenValidator<Jwt> {

    static final String CLAIM = "type";
    static final String ACCESS = "access";
    static final String REFRESH = "refresh";

    private final String expectedType;

    public TokenTypeValidator(String expectedType) {
        this.expectedType = expectedType;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        if (expectedType.equals(token.getClaims().get(CLAIM))) {
            return OAuth2TokenValidatorResult.success();
        }
        return OAuth2TokenValidatorResult.failure(new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
                "Expected a token of type " + expectedType, null));
    }
}
