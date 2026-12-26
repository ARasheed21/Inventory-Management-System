package com.example.inventory.web.controllers;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.inventory.application.commands.RegisterDeviceCommand;
import com.example.inventory.application.commands.RemoveDeviceCommand;
import com.example.inventory.application.handlers.RegisterDeviceCommandHandler;
import com.example.inventory.application.handlers.RemoveDeviceCommandHandler;
import com.example.inventory.web.api.ApiErrorBody;
import com.example.inventory.web.dto.ApiError;
import com.example.inventory.web.dto.RegisterDeviceRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/devices/current")
@Tag(name = "Push messages", description = "Which phone receives push messages about orders")
public class DeviceController {

    /** Names the login that an access token belongs to. */
    private static final String SESSION_CLAIM = "sid";

    private final RegisterDeviceCommandHandler registerDeviceCommandHandler;
    private final RemoveDeviceCommandHandler removeDeviceCommandHandler;

    public DeviceController(RegisterDeviceCommandHandler registerDeviceCommandHandler,
            RemoveDeviceCommandHandler removeDeviceCommandHandler) {
        this.registerDeviceCommandHandler = registerDeviceCommandHandler;
        this.removeDeviceCommandHandler = removeDeviceCommandHandler;
    }

    @PutMapping
    @Operation(summary = "Receive push messages on this phone", description = "Sends messages about the customer's orders to this phone until the login ends. Send the installation id after every login and whenever it changes; sending it again changes nothing. A phone belongs to the login that registered it last. The messages are described in push/notifications.md.")
    @ApiResponse(responseCode = "204", description = "This phone receives messages", content = @Content)
    @ApiResponse(responseCode = "400", description = "The installation id is missing or too long",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Not signed in, or the login has ended",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<?> registerDevice(@Parameter(hidden = true) @AuthenticationPrincipal Jwt token,
            @Valid @RequestBody RegisterDeviceRequest request) {
        // Null in a token from before the claim: also 401, so the client gets itself a new one
        String sessionId = token.getClaimAsString(SESSION_CLAIM);
        if (sessionId == null || !registerDeviceCommandHandler
                .handle(new RegisterDeviceCommand(sessionId, request.installationId()))) {
            return ResponseEntity.status(401).body(ApiErrorBody.of(401, "Unauthorized",
                    "This login has ended. Refresh the token or log in again.", "/devices/current"));
        }
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    @Operation(summary = "Stop push messages on this phone", description = "Not needed before a logout, which stops them too.")
    @ApiResponse(responseCode = "204", description = "This phone receives no messages, also if it never did")
    @ApiResponse(responseCode = "401", description = "Not signed in",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<Void> removeDevice(@Parameter(hidden = true) @AuthenticationPrincipal Jwt token) {
        removeDeviceCommandHandler.handle(new RemoveDeviceCommand(token.getClaimAsString(SESSION_CLAIM)));
        return ResponseEntity.noContent().build();
    }
}
