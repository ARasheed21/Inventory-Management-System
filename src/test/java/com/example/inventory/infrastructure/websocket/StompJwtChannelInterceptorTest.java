package com.example.inventory.infrastructure.websocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.inventory.TestOrders;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import com.example.inventory.application.handlers.GetOrderQueryHandler;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.SKU;
import com.example.inventory.infrastructure.security.JwtAuthenticationConverter;

class StompJwtChannelInterceptorTest {

    /** Knows two tokens, "customer-token" and "warehouse-token"; refuses everything else. */
    private static final JwtDecoder DECODER = token -> switch (token) {
        case "customer-token" -> jwt("customer", "ROLE_CUSTOMER");
        case "warehouse-token" -> jwt("warehouse", "ROLE_WAREHOUSE");
        default -> throw new BadJwtException("bad token");
    };

    private final OrderRepository orders = mock(OrderRepository.class);

    private final StompJwtChannelInterceptor interceptor = new StompJwtChannelInterceptor(DECODER,
            new JwtAuthenticationConverter(), new GetOrderQueryHandler(orders));

    @BeforeEach
    void twoCustomersHaveOneOrderEach() {
        when(orders.findById(any())).thenReturn(Optional.empty());
        when(orders.findById("own-order")).thenReturn(Optional.of(order("own-order", "customer")));
        when(orders.findById("other-order")).thenReturn(Optional.of(order("other-order", "somebody-else")));
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = { "CONNECT", "STOMP" })
    void connectingWithoutATokenIsRefused(StompCommand command) {
        assertRefused(StompHeaderAccessor.create(command));
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = { "CONNECT", "STOMP" })
    void connectingWithABadTokenIsRefused(StompCommand command) {
        assertRefused(withToken(command, "forged"));
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = { "CONNECT", "STOMP" })
    void connectingWithAnAccessTokenIdentifiesTheUser(StompCommand command) {
        StompHeaderAccessor frame = withToken(command, "customer-token");

        send(frame);

        assertEquals("customer", frame.getUser().getName());
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = { "SUBSCRIBE", "SEND" })
    void framesFromAConnectionThatNeverSignedInAreRefused(StompCommand command) {
        StompHeaderAccessor frame = StompHeaderAccessor.create(command);
        frame.setDestination("/user/queue/orders");

        assertRefused(frame);
    }

    @ParameterizedTest
    @ValueSource(strings = { "/user/queue/orders", "/topic/orders/own-order" })
    void customerMaySubscribeToTheirOwnUpdates(String destination) {
        assertAccepted(subscribe("customer-token", destination));
    }

    @ParameterizedTest
    @ValueSource(strings = { "/topic/orders/other-order", "/topic/orders/no-such-order", "/topic/orders",
            "/topic/orders/*", "/topic/orders/**", "/topic/**", "/**", "/topic/orders/own-order/*",
            "/queue/orders", "/queue/orders-user1234", "/user/somebody-else/queue/orders", "/user/queue/other" })
    void customerMayNotSubscribeToAnythingElse(String destination) {
        assertRefused(subscribe("customer-token", destination));
    }

    @ParameterizedTest
    @ValueSource(strings = { "/user/queue/orders", "/topic/orders", "/topic/orders/own-order",
            "/topic/orders/other-order" })
    void staffMaySubscribeToAnyOrder(String destination) {
        assertAccepted(subscribe("warehouse-token", destination));
    }

    @ParameterizedTest
    @ValueSource(strings = { "/topic/orders/*", "/topic/**", "/queue/orders-user1234" })
    void staffMayNotSubscribeWithWildcardsOrToRawQueues(String destination) {
        assertRefused(subscribe("warehouse-token", destination));
    }

    @Test
    void subscribingWithoutADestinationIsRefused() {
        assertRefused(signedIn(StompCommand.SUBSCRIBE, "customer-token"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "customer-token", "warehouse-token" })
    void clientsMayNotSend(String token) {
        StompHeaderAccessor frame = signedIn(StompCommand.SEND, token);
        frame.setDestination("/topic/orders/own-order");

        assertRefused(frame);
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = { "UNSUBSCRIBE", "DISCONNECT" })
    void leavingIsAlwaysAllowed(StompCommand command) {
        assertAccepted(StompHeaderAccessor.create(command));
    }

    @Test
    void heartbeatsPass() {
        assertAccepted(StompHeaderAccessor.createForHeartbeat());
    }

    private void assertAccepted(StompHeaderAccessor frame) {
        assertNotNull(send(frame));
    }

    private StompHeaderAccessor subscribe(String token, String destination) {
        StompHeaderAccessor frame = signedIn(StompCommand.SUBSCRIBE, token);
        frame.setDestination(destination);
        return frame;
    }

    /** Spring puts the user from CONNECT on every later frame of the session. */
    private static StompHeaderAccessor signedIn(StompCommand command, String token) {
        StompHeaderAccessor frame = StompHeaderAccessor.create(command);
        frame.setUser(new JwtAuthenticationConverter().convert(DECODER.decode(token)));
        return frame;
    }

    private static Order order(String id, String customerId) {
        return TestOrders.create(id, customerId,
                List.of(new OrderItem("product-1", "Product", 1, new Money("9.99", "USD"), SKU.of("product-1"))),
                Instant.now());
    }

    private void assertRefused(StompHeaderAccessor frame) {
        assertThrows(MessageDeliveryException.class, () -> send(frame));
    }

    private Message<?> send(StompHeaderAccessor frame) {
        frame.setLeaveMutable(true);
        return interceptor.preSend(MessageBuilder.createMessage(new byte[0], frame.getMessageHeaders()), null);
    }

    private static StompHeaderAccessor withToken(StompCommand command, String token) {
        StompHeaderAccessor frame = StompHeaderAccessor.create(command);
        frame.addNativeHeader("Authorization", "Bearer " + token);
        return frame;
    }

    private static Jwt jwt(String username, String role) {
        return Jwt.withTokenValue("token").header("alg", "none").subject(username)
                .claim("roles", List.of(role)).build();
    }
}
