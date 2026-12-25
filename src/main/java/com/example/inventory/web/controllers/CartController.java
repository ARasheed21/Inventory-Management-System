package com.example.inventory.web.controllers;

import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import com.example.inventory.application.handlers.CartHandler;
import com.example.inventory.application.handlers.CheckOutCartCommandHandler;
import com.example.inventory.web.dto.ApiError;
import com.example.inventory.web.dto.CartItemRequest;
import com.example.inventory.web.dto.CartResponse;
import com.example.inventory.web.dto.CheckoutRequest;
import com.example.inventory.web.dto.OrderResponse;
import com.example.inventory.web.mapper.OrderMapper;

@RestController
@RequestMapping("/cart")
@Tag(name = "Cart", description = "Shopping-cart endpoints scoped to the authenticated customer")
public class CartController {

    private final CartHandler cartHandler;
    private final CheckOutCartCommandHandler checkOutCartCommandHandler;
    private final OrderMapper orderMapper;

    public CartController(CartHandler cartHandler, CheckOutCartCommandHandler checkOutCartCommandHandler,
            OrderMapper orderMapper) {
        this.cartHandler = cartHandler;
        this.checkOutCartCommandHandler = checkOutCartCommandHandler;
        this.orderMapper = orderMapper;
    }

    @GetMapping
    @Operation(summary = "List cart items", description = "Returns all cart items owned by the authenticated user.")
    @ApiResponse(responseCode = "200", description = "Cart items returned (possibly empty)")
    public ResponseEntity<List<CartResponse>> getCart(Principal principal) {
        return ResponseEntity.ok(cartHandler.getCart(principal.getName()).stream()
                .map(item -> new CartResponse(item.id(), item.customerId(), item.productId(), item.quantity()))
                .toList());
    }

    @PostMapping
    @Operation(summary = "Add an item to the cart", description = "Creates a new cart item for the authenticated user.")
    @ApiResponse(responseCode = "200", description = "Cart item created")
    @ApiResponse(responseCode = "400", description = "Validation failed (blank productId, quantity < 1, unknown product)")
    public ResponseEntity<CartResponse> addCartItem(
            @Parameter(hidden = true) Principal principal,
            @Valid @RequestBody CartItemRequest request) {
        var item = cartHandler.addCartItem(principal.getName(), request.productId(), request.quantity());
        return ResponseEntity.ok(new CartResponse(item.id(), item.customerId(), item.productId(), item.quantity()));
    }

    @PostMapping("/checkout")
    @Operation(summary = "Order the whole cart", description = "Creates a pending order from everything in the cart, reserves its units for 15 minutes and empties the cart, or changes nothing. Safe to send again after a lost reply: the cart is empty then, which returns 409 instead of a second order.")
    @ApiResponse(responseCode = "201", description = "Order created and cart emptied")
    @ApiResponse(responseCode = "400", description = "Invalid address, products in different currencies, or a product that no longer exists",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "The cart is empty, not enough stock is available, or the order kept colliding with other changes and can be sent again",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<OrderResponse> checkOut(
            @Parameter(hidden = true) Principal principal,
            @Valid @RequestBody CheckoutRequest request) {
        var order = checkOutCartCommandHandler
                .handle(orderMapper.toCheckOutCartCommand(principal.getName(), request));
        return ResponseEntity.status(HttpStatus.CREATED).body(orderMapper.toWebResponse(order));
    }

    @PutMapping("/{itemId}")
    @Operation(summary = "Update a cart item", description = "Updates quantity (and optionally product) of one of the authenticated user's cart items.")
    @ApiResponse(responseCode = "200", description = "Cart item updated")
    @ApiResponse(responseCode = "400", description = "Validation failed or quantity < 1")
    @ApiResponse(responseCode = "404", description = "Cart item not found for this user")
    public ResponseEntity<CartResponse> updateCartItem(
            @Parameter(hidden = true) Principal principal,
            @Parameter(description = "Cart item identifier") @PathVariable String itemId,
            @Valid @RequestBody com.example.inventory.web.dto.UpdateCartItemRequest request) {
        var item = cartHandler.updateCartItem(principal.getName(), itemId, request.productId(), request.quantity());
        return ResponseEntity.ok(new CartResponse(item.id(), item.customerId(), item.productId(), item.quantity()));
    }

    @DeleteMapping("/{itemId}")
    @Operation(summary = "Remove a cart item", description = "Deletes one of the authenticated user's cart items.")
    @ApiResponse(responseCode = "204", description = "Cart item removed")
    @ApiResponse(responseCode = "404", description = "Cart item not found for this user")
    public ResponseEntity<Void> deleteCartItem(
            @Parameter(hidden = true) Principal principal,
            @Parameter(description = "Cart item identifier") @PathVariable String itemId) {
        cartHandler.deleteCartItem(principal.getName(), itemId);
        return ResponseEntity.noContent().build();
    }
}
