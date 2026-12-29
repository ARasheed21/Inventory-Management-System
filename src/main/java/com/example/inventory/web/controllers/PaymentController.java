package com.example.inventory.web.controllers;

import java.io.IOException;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.inventory.application.Requester;
import com.example.inventory.application.commands.ConfirmPaymentCommand;
import com.example.inventory.application.commands.StartPaymentCommand;
import com.example.inventory.application.dto.PaymentSession;
import com.example.inventory.application.handlers.ConfirmPaymentCommandHandler;
import com.example.inventory.application.handlers.GetOrderPaymentsQueryHandler;
import com.example.inventory.application.handlers.StartPaymentCommandHandler;
import com.example.inventory.application.queries.GetOrderPaymentsQuery;
import com.example.inventory.infrastructure.payments.PaymobCallbacks;
import com.example.inventory.web.dto.ApiError;
import com.example.inventory.web.dto.OrderPaymentResponse;
import com.example.inventory.web.dto.PaymentSessionResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@Tag(name = "Payments", description = "Paying for orders through the payment service")
public class PaymentController {

    /** Paymob's messages have a few kilobytes. Anyone can send here, so nothing larger is read. */
    private static final int LARGEST_MESSAGE = 64 * 1024;

    private final StartPaymentCommandHandler startPaymentCommandHandler;
    private final ConfirmPaymentCommandHandler confirmPaymentCommandHandler;
    private final GetOrderPaymentsQueryHandler getOrderPaymentsQueryHandler;
    private final PaymobCallbacks paymobCallbacks;
    private final ObjectMapper objectMapper;

    public PaymentController(StartPaymentCommandHandler startPaymentCommandHandler,
            ConfirmPaymentCommandHandler confirmPaymentCommandHandler,
            GetOrderPaymentsQueryHandler getOrderPaymentsQueryHandler, PaymobCallbacks paymobCallbacks,
            ObjectMapper objectMapper) {
        this.startPaymentCommandHandler = startPaymentCommandHandler;
        this.confirmPaymentCommandHandler = confirmPaymentCommandHandler;
        this.getOrderPaymentsQueryHandler = getOrderPaymentsQueryHandler;
        this.paymobCallbacks = paymobCallbacks;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/orders/{id}/payment-session")
    @Operation(summary = "Start to pay for an order", description = "Starts a payment over the amount of the order and returns what the app needs to open the checkout. The order becomes PAID only when the payment service confirms it to the server: wait for the update on /topic/orders/{id}, or load the order again. Paying can fail and be started again until the reservation expires.")
    @ApiResponse(responseCode = "200", description = "Payment started")
    @ApiResponse(responseCode = "404", description = "No such order for this user")
    @ApiResponse(responseCode = "409", description = "The order is not pending, its reservation expired, its currency cannot be paid, or its address has no recipientName or phone. The message says which")
    @ApiResponse(responseCode = "503", description = "The payment service does not answer. No new payment was started, and the request can be sent again",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<PaymentSessionResponse> startPayment(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id,
            Authentication authentication) {
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        PaymentSession session = startPaymentCommandHandler
                .handle(new StartPaymentCommand(id, new Requester(authentication.getName(), admin)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new PaymentSessionResponse(session.provider(), session.publicKey(), session.clientSecret()));
    }

    @GetMapping("/admin/orders/{id}/payments")
    @Operation(summary = "List the payments of an order", description = "Every time that the customer started to pay, oldest first, with what happened and what became of refunds. Empty when nobody started to pay, or when payments are simulated.")
    @ApiResponse(responseCode = "200", description = "Payments listed")
    @ApiResponse(responseCode = "404", description = "No such order")
    public List<OrderPaymentResponse> orderPayments(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id) {
        return getOrderPaymentsQueryHandler.handle(new GetOrderPaymentsQuery(id)).stream()
                .map(OrderPaymentResponse::of).toList();
    }

    @PostMapping("/payments/paymob/callback")
    @SecurityRequirements
    @Operation(summary = "Receive a payment result from Paymob", description = "For Paymob only, not for apps. Needs no login, because the signature proves who sent the message. The same message can come any number of times. Messages about payments that this server did not start change nothing.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    description = "Paymob's transaction callback",
                    content = @Content(mediaType = "application/json", schema = @Schema(type = "object"))))
    @ApiResponse(responseCode = "200", description = "Message received", content = @Content)
    @ApiResponse(responseCode = "400", description = "The message cannot be read")
    @ApiResponse(responseCode = "401", description = "The signature is missing or wrong")
    @ApiResponse(responseCode = "409", description = "The payment kept colliding with other changes. The message can be sent again")
    public ResponseEntity<Void> paymobCallback(
            @Parameter(description = "Paymob's signature of the message") @RequestParam(name = "hmac", required = false) String hmac,
            @Parameter(hidden = true) HttpServletRequest request) throws IOException {
        JsonNode message = read(request);
        if (!paymobCallbacks.isGenuine(message, hmac)) {
            throw new org.springframework.security.authentication.BadCredentialsException("Wrong signature");
        }
        paymobCallbacks.read(message).map(ConfirmPaymentCommand::new)
                .ifPresent(confirmPaymentCommandHandler::handle);
        return ResponseEntity.status(HttpStatus.OK).build();
    }

    private JsonNode read(HttpServletRequest request) throws IOException {
        byte[] body = request.getInputStream().readNBytes(LARGEST_MESSAGE + 1);
        if (body.length > LARGEST_MESSAGE) {
            throw new IllegalArgumentException("The message is too large");
        }
        try {
            JsonNode message = objectMapper.readTree(body);
            if (message != null && message.isObject()) {
                return message;
            }
        } catch (JsonProcessingException ex) {
            // Its text quotes the message, which can hold customer data
        }
        throw new IllegalArgumentException("The message cannot be read");
    }
}
