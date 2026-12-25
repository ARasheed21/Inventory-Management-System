package com.example.inventory.web.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import java.security.Principal;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.inventory.infrastructure.security.LoginSessions;
import com.example.inventory.infrastructure.security.LoginRateLimiter;
import com.example.inventory.infrastructure.security.UserRegistry;
import com.example.inventory.web.dto.ApiError;
import com.example.inventory.web.dto.AuthResponse;
import com.example.inventory.web.dto.LoginRequest;
import com.example.inventory.web.dto.RefreshRequest;
import com.example.inventory.web.dto.RegisterRequest;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/auth")
@Tag(name = "Authentication", description = "Registration, login, token refresh, logout, and current-user endpoints")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final UserRegistry userRegistry;
    private final LoginSessions loginSessions;
    private final PasswordEncoder passwordEncoder;
    private final LoginRateLimiter loginRateLimiter;

    public AuthController(AuthenticationManager authenticationManager, UserRegistry userRegistry,
            LoginSessions loginSessions, PasswordEncoder passwordEncoder, LoginRateLimiter loginRateLimiter) {
        this.authenticationManager = authenticationManager;
        this.userRegistry = userRegistry;
        this.loginSessions = loginSessions;
        this.passwordEncoder = passwordEncoder;
        this.loginRateLimiter = loginRateLimiter;
    }

    @PostMapping("/register")
    @SecurityRequirements
    @Operation(summary = "Register a new customer account",
            description = "Creates an account with ROLE_CUSTOMER and returns tokens immediately. "
                    + "Passwords must be at least 8 characters and contain a letter and a digit.")
    @ApiResponse(responseCode = "201", description = "Account created; returns username plus access/refresh tokens",
            content = @io.swagger.v3.oas.annotations.media.Content(
                    mediaType = "application/json",
                    schema = @io.swagger.v3.oas.annotations.media.Schema(implementation = com.example.inventory.web.dto.RegisterResponse.class)))
    @ApiResponse(responseCode = "400", description = "Validation failed (blank fields, bad email, weak password)",
            content = @io.swagger.v3.oas.annotations.media.Content(
                    mediaType = "application/json",
                    schema = @io.swagger.v3.oas.annotations.media.Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Username or email already registered")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request) {
        if (userRegistry.existsByUsernameOrEmail(request.username(), request.email())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(com.example.inventory.web.api.ApiErrorBody.of(409, "Conflict",
                            "Username or email already registered", "/auth/register"));
        }
        UserRegistry.RegisteredUser user = userRegistry.register(
                request.username(), request.email(), request.password(), passwordEncoder);
        var tokens = loginSessions.start(user);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new com.example.inventory.web.dto.RegisterResponse(
                        user.username(),
                        tokens.accessToken(),
                        tokens.refreshToken(),
                        tokens.expiresIn()));
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Login with username and password",
            description = "Returns JWT access + refresh tokens. Rate limited per username: after "
                    + "security.login.max-attempts failures within the window, requests return 429 until it expires.")
    @ApiResponse(responseCode = "200", description = "Authenticated; returns AuthResponse",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = AuthResponse.class)))
    @ApiResponse(responseCode = "401", description = "Invalid username or password")
    @ApiResponse(responseCode = "429", description = "Too many failed attempts; account temporarily locked")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        if (loginRateLimiter.isLocked(request.username())) {
            return tooManyAttempts();
        }
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.username(), request.password()));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            var user = userRegistry.findByUsername(request.username());
            if (user.isEmpty()) {
                return unauthorized("/auth/login", "Unknown user");
            }
            return ResponseEntity.ok(loginSessions.start(user.get()));
        } catch (AuthenticationException ex) {
            loginRateLimiter.recordFailure(request.username());
            return unauthorized("/auth/login", "Invalid username or password");
        }
    }

    private ResponseEntity<Map<String, Object>> tooManyAttempts() {
        return ResponseEntity.status(429)
                .body(Map.of(
                        "status", 429,
                        "error", "Too Many Requests",
                        "message", "Too many failed login attempts. Try again later.",
                        "path", "/auth/login"));
    }

    @PostMapping("/refresh")
    @SecurityRequirements
    @Operation(summary = "Exchange a refresh token for a new token pair",
            description = "A refresh token works once: store the new one from the answer. The previous token is still "
                    + "accepted for 30 seconds, so a refresh whose answer got lost can be repeated. Using an old token "
                    + "after that ends the login, and the user has to log in again.")
    @ApiResponse(responseCode = "200", description = "New tokens issued",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = AuthResponse.class)))
    @ApiResponse(responseCode = "401", description = "Invalid, expired or already used refresh token, or logged out",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<?> refresh(@Valid @RequestBody RefreshRequest request) {
        return loginSessions.refresh(request.refreshToken())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> unauthorized("/auth/refresh", "Invalid refresh token"));
    }

    @PostMapping("/logout")
    @SecurityRequirements
    @Operation(summary = "Log out on this device",
            description = "Ends the login that the refresh token belongs to; other devices stay logged in. The app must "
                    + "forget both tokens: an access token still works until it expires, at most 15 minutes.")
    @ApiResponse(responseCode = "204", description = "Logged out, also if the token was unknown or expired")
    @ApiResponse(responseCode = "400", description = "No refresh token sent",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        loginSessions.end(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    @Operation(summary = "Get the current user's profile",
            description = "Resolves the authenticated principal and returns id, username, email, and ROLE_-prefixed roles.")
    @ApiResponse(responseCode = "200", description = "Profile of the authenticated user")
    @ApiResponse(responseCode = "401", description = "No valid bearer token")
    public ResponseEntity<Map<String, Object>> me(
            @Parameter(hidden = true) Principal principal) {
        if (principal == null) {
            return ResponseEntity.status(401).build();
        }

        return userRegistry.findByUsername(principal.getName())
                .map(user -> ResponseEntity.ok(Map.of(
                        "userId", user.id(),
                        "username", user.username(),
                        "email", user.email(),
                        "roles", user.roles().stream()
                                .map(role -> role.startsWith("ROLE_") ? role : "ROLE_" + role)
                                .toList())))
                .orElseGet(() -> ResponseEntity.status(401).build());
    }

    private ResponseEntity<Map<String, Object>> unauthorized(String path, String message) {
        return ResponseEntity.status(401)
                .body(com.example.inventory.web.api.ApiErrorBody.of(401, "Unauthorized", message, path));
    }
}
