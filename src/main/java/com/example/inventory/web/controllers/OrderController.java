package com.example.inventory.web.controllers;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.inventory.application.Requester;
import com.example.inventory.application.commands.CancelOrderCommand;
import com.example.inventory.application.commands.PlaceOrderCommand;
import com.example.inventory.application.commands.ProcessPaymentCommand;
import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.queries.GetFulfillmentOrderQuery;
import com.example.inventory.application.queries.GetFulfillmentQueueQuery;
import com.example.inventory.application.queries.GetOrderQuery;
import com.example.inventory.application.queries.GetOrderTimelineQuery;
import com.example.inventory.application.queries.ListOrdersQuery;
import com.example.inventory.application.handlers.CancelOrderCommandHandler;
import com.example.inventory.application.handlers.DeliverOrderCommandHandler;
import com.example.inventory.application.handlers.GetFulfillmentOrderQueryHandler;
import com.example.inventory.application.handlers.GetOrderQueryHandler;
import com.example.inventory.application.handlers.GetOrderTimelineQueryHandler;
import com.example.inventory.application.handlers.ListOrdersQueryHandler;
import com.example.inventory.application.handlers.PlaceOrderCommandHandler;
import com.example.inventory.application.handlers.ProcessPaymentCommandHandler;
import com.example.inventory.application.handlers.ShipOrderCommandHandler;
import com.example.inventory.web.dto.CreateOrderRequest;
import com.example.inventory.web.dto.OrderListResponse;
import com.example.inventory.web.dto.OrderTimelineEntryResponse;
import com.example.inventory.web.mapper.OrderMapper;

@RestController
@Validated
@Tag(name = "Orders", description = "Order management endpoints")
public class OrderController {

    private final PlaceOrderCommandHandler placeOrderCommandHandler;
    private final GetOrderQueryHandler getOrderQueryHandler;
    private final GetOrderTimelineQueryHandler getOrderTimelineQueryHandler;
    private final ListOrdersQueryHandler listOrdersQueryHandler;
    private final ProcessPaymentCommandHandler processPaymentCommandHandler;
    private final CancelOrderCommandHandler cancelOrderCommandHandler;
    private final ShipOrderCommandHandler shipOrderCommandHandler;
    private final DeliverOrderCommandHandler deliverOrderCommandHandler;
    private final com.example.inventory.application.handlers.GetFulfillmentQueueQueryHandler fulfillmentQueueQueryHandler;
    private final GetFulfillmentOrderQueryHandler fulfillmentOrderQueryHandler;
    private final OrderMapper orderMapper;
    private final com.example.inventory.infrastructure.websocket.OrderWebSocketService orderWebSocketService;

    public OrderController(PlaceOrderCommandHandler placeOrderCommandHandler,
            GetOrderQueryHandler getOrderQueryHandler,
            GetOrderTimelineQueryHandler getOrderTimelineQueryHandler,
            ListOrdersQueryHandler listOrdersQueryHandler,
            ProcessPaymentCommandHandler processPaymentCommandHandler,
            CancelOrderCommandHandler cancelOrderCommandHandler,
            ShipOrderCommandHandler shipOrderCommandHandler,
            DeliverOrderCommandHandler deliverOrderCommandHandler,
            com.example.inventory.application.handlers.GetFulfillmentQueueQueryHandler fulfillmentQueueQueryHandler,
            GetFulfillmentOrderQueryHandler fulfillmentOrderQueryHandler,
            OrderMapper orderMapper,
            com.example.inventory.infrastructure.websocket.OrderWebSocketService orderWebSocketService) {
        this.placeOrderCommandHandler = placeOrderCommandHandler;
        this.getOrderQueryHandler = getOrderQueryHandler;
        this.getOrderTimelineQueryHandler = getOrderTimelineQueryHandler;
        this.listOrdersQueryHandler = listOrdersQueryHandler;
        this.processPaymentCommandHandler = processPaymentCommandHandler;
        this.cancelOrderCommandHandler = cancelOrderCommandHandler;
        this.shipOrderCommandHandler = shipOrderCommandHandler;
        this.deliverOrderCommandHandler = deliverOrderCommandHandler;
        this.fulfillmentQueueQueryHandler = fulfillmentQueueQueryHandler;
        this.fulfillmentOrderQueryHandler = fulfillmentOrderQueryHandler;
        this.orderMapper = orderMapper;
        this.orderWebSocketService = orderWebSocketService;
    }

    @PostMapping("/orders")
    @Operation(summary = "Create a new order", description = "Creates a pending order and reserves its units for 15 minutes. All lines are reserved, or none.")
    @ApiResponse(responseCode = "201", description = "Order created")
    @ApiResponse(responseCode = "400", description = "Invalid request body or unknown product")
    @ApiResponse(responseCode = "409", description = "Not enough stock available, or the order kept colliding with other changes and can be sent again",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<com.example.inventory.web.dto.OrderResponse> createOrder(
            @Valid @RequestBody CreateOrderRequest request, Authentication authentication) {
        CreateOrderRequest effectiveRequest = request;
        if (authentication != null && !isAdmin(authentication)) {
            effectiveRequest = new CreateOrderRequest(authentication.getName(), request.items(),
                    request.shippingAddress());
        }
        PlaceOrderCommand command = orderMapper.toPlaceOrderCommand(effectiveRequest);
        OrderResponse orderResponse = placeOrderCommandHandler.handle(command);
        return ResponseEntity.status(HttpStatus.CREATED).body(orderMapper.toWebResponse(orderResponse));
    }

    @GetMapping("/orders/{id}")
    @Operation(summary = "Get one order", description = "Fetches an order by its identifier.")
    @ApiResponse(responseCode = "200", description = "Order found")
    @ApiResponse(responseCode = "404", description = "No such order for this user",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<com.example.inventory.web.dto.OrderResponse> getOrder(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id,
            Authentication authentication) {
        OrderResponse orderResponse = getOrderQueryHandler.handle(new GetOrderQuery(id, requester(authentication)));
        return ResponseEntity.ok(orderMapper.toWebResponse(orderResponse));
    }

    @GetMapping("/orders/{id}/timeline")
    @Operation(summary = "Get the timeline of an order", description = "Every status the order has had and when it got it, oldest first. It starts with PENDING, when the order was placed.")
    @ApiResponse(responseCode = "200", description = "Timeline returned")
    @ApiResponse(responseCode = "404", description = "No such order for this user",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<List<OrderTimelineEntryResponse>> getOrderTimeline(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id,
            Authentication authentication) {
        return ResponseEntity.ok(getOrderTimelineQueryHandler
                .handle(new GetOrderTimelineQuery(id, requester(authentication))).stream()
                .map(orderMapper::toWebTimelineEntry)
                .toList());
    }

    @GetMapping("/orders")
    @Operation(summary = "List orders", description = "One page of orders, newest first, optionally filtered by status. Non-admin callers are always scoped to their own orders.")
    @ApiResponse(responseCode = "200", description = "Orders listed")
    @ApiResponse(responseCode = "400", description = "Unknown status",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<OrderListResponse> listOrders(
            @Parameter(description = "Optional customer identifier (admin only)") @RequestParam(required = false) String customerId,
            @Parameter(description = "Optional status filter") @RequestParam(required = false) String status,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size (1-100)") @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        String effectiveCustomerId = customerId;
        if (!isAdmin(authentication)) {
            effectiveCustomerId = authentication != null ? authentication.getName() : null;
        }
        return ResponseEntity.ok(orderMapper.toWebPage(listOrdersQueryHandler
                .handle(new ListOrdersQuery(effectiveCustomerId, status, page, size))));
    }

    @GetMapping("/orders/status/{orderId}")
    @Operation(summary = "Get order status", description = "Returns the current status of an order.")
    @ApiResponse(responseCode = "200", description = "Order status returned")
    @ApiResponse(responseCode = "404", description = "No such order for this user",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<Map<String, Object>> getOrderStatus(
            @Parameter(description = "Unique order identifier") @PathVariable("orderId") String orderId,
            Authentication authentication) {
        com.example.inventory.web.dto.OrderResponse orderResponse = orderMapper.toWebResponse(
                getOrderQueryHandler.handle(new GetOrderQuery(orderId, requester(authentication))));
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("orderId", orderId);
        payload.put("status", orderResponse.status());
        payload.put("reservationSecondsRemaining", orderResponse.reservationSecondsRemaining());
        return ResponseEntity.ok(payload);
    }

    @PostMapping("/orders/{id}/payment")
    @Operation(summary = "Pay for an order without money", description = "For development only: marks a pending order as paid and takes its units out of stock. A server that takes real payments refuses it with 409; use /orders/{id}/payment-session there.")
    @ApiResponse(responseCode = "200", description = "Payment processed")
    @ApiResponse(responseCode = "409", description = "The server takes real payments, the reservation expired, the order is not pending, or the payment kept colliding with other changes and can be sent again. The message says which",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such order for this user",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<com.example.inventory.web.dto.OrderResponse> processPayment(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id,
            Authentication authentication) {
        OrderResponse orderResponse = processPaymentCommandHandler
                .handle(new ProcessPaymentCommand(id, requester(authentication)));
        return ResponseEntity.ok(orderMapper.toWebResponse(orderResponse));
    }

    @PostMapping("/orders/{id}/cancel")
    @Operation(summary = "Cancel an order", description = "Cancels an order when allowed by the domain lifecycle and makes its units available again.")
    @ApiResponse(responseCode = "200", description = "Order cancelled")
    @ApiResponse(responseCode = "409", description = "The order is not pending, or the request kept colliding with other changes and can be sent again. The message says which",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such order for this user",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<com.example.inventory.web.dto.OrderResponse> cancelOrder(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id,
            Authentication authentication) {
        OrderResponse orderResponse = cancelOrderCommandHandler
                .handle(new CancelOrderCommand(id, requester(authentication)));
        return ResponseEntity.ok(orderMapper.toWebResponse(orderResponse));
    }

    @PostMapping("/orders/{id}/notify-test")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> notifyTest(@PathVariable("id") String id) {
        orderWebSocketService.publishOrderUpdate(id, Map.of("orderId", id, "status", "TEST_UPDATE"));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/orders/{id}/notify-user/{username}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> notifyUser(@PathVariable("id") String id, @PathVariable("username") String username) {
        orderWebSocketService.publishToUser(username, Map.of("orderId", id, "status", "USER_UPDATE"));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/orders/{id}/ship")
    @PreAuthorize("hasAnyRole('WAREHOUSE', 'ADMIN')")
    @Operation(summary = "Ship a paid order", description = "Transitions a paid order to the shipped state.")
    @ApiResponse(responseCode = "200", description = "Order shipped")
    @ApiResponse(responseCode = "404", description = "No such order",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    @ApiResponse(responseCode = "409", description = "The order is not paid, or it was shipped already",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<com.example.inventory.web.dto.OrderResponse> shipOrder(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id) {
        OrderResponse orderResponse = shipOrderCommandHandler.handle(
                new com.example.inventory.application.commands.ShipOrderCommand(id));
        return ResponseEntity.ok(orderMapper.toWebResponse(orderResponse));
    }

    @PostMapping("/orders/{id}/deliver")
    @PreAuthorize("hasAnyRole('WAREHOUSE', 'ADMIN')")
    @Operation(summary = "Deliver a shipped order", description = "Transitions a shipped order to the delivered state.")
    @ApiResponse(responseCode = "200", description = "Order delivered")
    @ApiResponse(responseCode = "404", description = "No such order",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    @ApiResponse(responseCode = "409", description = "The order is not shipped, or it was delivered already",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<com.example.inventory.web.dto.OrderResponse> deliverOrder(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id) {
        OrderResponse orderResponse = deliverOrderCommandHandler.handle(
                new com.example.inventory.application.commands.DeliverOrderCommand(id));
        return ResponseEntity.ok(orderMapper.toWebResponse(orderResponse));
    }

    @GetMapping("/fulfillment/orders")
    @PreAuthorize("hasAnyRole('WAREHOUSE', 'ADMIN')")
    @Operation(summary = "Fulfillment queue", description = "One page of the PAID and SHIPPED orders of all customers, oldest first. DELIVERED orders are listed only with that status filter.")
    @ApiResponse(responseCode = "200", description = "Fulfillment queue returned")
    @ApiResponse(responseCode = "400", description = "Unknown status",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<OrderListResponse> fulfillmentQueue(
            @Parameter(description = "Optional status filter (PAID, SHIPPED, DELIVERED)") @RequestParam(required = false) String status,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size (1-100)") @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(orderMapper.toWebPage(fulfillmentQueueQueryHandler
                .handle(new GetFulfillmentQueueQuery(status, page, size))));
    }

    @GetMapping("/fulfillment/orders/{id}")
    @PreAuthorize("hasAnyRole('WAREHOUSE', 'ADMIN')")
    @Operation(summary = "Get one order to fulfill", description = "Any customer's order that is PAID, SHIPPED or DELIVERED.")
    @ApiResponse(responseCode = "200", description = "Order found")
    @ApiResponse(responseCode = "404", description = "No such order, or it was never paid",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = com.example.inventory.web.dto.ApiError.class)))
    public ResponseEntity<com.example.inventory.web.dto.OrderResponse> fulfillmentOrder(
            @Parameter(description = "Unique order identifier") @PathVariable("id") String id) {
        return ResponseEntity.ok(orderMapper.toWebResponse(
                fulfillmentOrderQueryHandler.handle(new GetFulfillmentOrderQuery(id))));
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    private Requester requester(Authentication authentication) {
        return new Requester(authentication != null ? authentication.getName() : null, isAdmin(authentication));
    }
}
