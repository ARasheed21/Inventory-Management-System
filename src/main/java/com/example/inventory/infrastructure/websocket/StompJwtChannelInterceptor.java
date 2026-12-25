package com.example.inventory.infrastructure.websocket;

import java.security.Principal;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

import com.example.inventory.application.Requester;
import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.application.handlers.GetOrderQueryHandler;
import com.example.inventory.application.queries.GetOrderQuery;
import com.example.inventory.infrastructure.security.JwtAuthenticationConverter;

/**
 * Guards every frame a WebSocket client sends: connecting needs an access token, subscribing is limited
 * to the user's own queue and to order topics they may see, and sending is refused.
 */
@Component
public class StompJwtChannelInterceptor implements ChannelInterceptor {

    private static final String USER_QUEUE = "/user/queue/orders";
    private static final String ORDERS_TOPIC = "/topic/orders";
    private static final Pattern ORDER_TOPIC = Pattern.compile("/topic/orders/(?<orderId>[A-Za-z0-9_-]+)");
    private static final Set<String> STAFF_ROLES = Set.of("ROLE_ADMIN", "ROLE_WAREHOUSE");

    private final JwtDecoder jwtDecoder;
    private final JwtAuthenticationConverter jwtAuthenticationConverter;
    private final GetOrderQueryHandler getOrderQueryHandler;

    public StompJwtChannelInterceptor(JwtDecoder jwtDecoder,
            JwtAuthenticationConverter jwtAuthenticationConverter,
            GetOrderQueryHandler getOrderQueryHandler) {
        this.jwtDecoder = jwtDecoder;
        this.jwtAuthenticationConverter = jwtAuthenticationConverter;
        this.getOrderQueryHandler = getOrderQueryHandler;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getMessageType() == null) {
            throw new MessageDeliveryException(message, "Unsupported message");
        }
        // Switch on the message type, not the command: STOMP 1.2 clients may connect with CONNECT or STOMP.
        switch (accessor.getMessageType()) {
            case CONNECT -> accessor.setUser(authenticate(message, accessor));
            case SUBSCRIBE -> {
                if (!maySubscribe(accessor.getUser(), accessor.getDestination())) {
                    throw new MessageDeliveryException(message, "Not allowed to subscribe to this destination");
                }
            }
            case UNSUBSCRIBE, DISCONNECT, HEARTBEAT, OTHER -> {
                // nothing to protect: these neither read nor publish order updates
            }
            // The application has no inbound handlers, so a SEND could only fake a server push.
            default -> throw new MessageDeliveryException(message, "Clients may not send messages");
        }
        return message;
    }

    private boolean maySubscribe(Principal user, String destination) {
        if (!(user instanceof Authentication authentication) || destination == null) {
            return false;
        }
        if (USER_QUEUE.equals(destination)) {
            return true;
        }
        boolean staff = authentication.getAuthorities().stream()
                .anyMatch(authority -> STAFF_ROLES.contains(authority.getAuthority()));
        if (ORDERS_TOPIC.equals(destination)) {
            return staff;
        }
        // The broker treats destinations as patterns, so anything but a plain id must be refused.
        Matcher orderTopic = ORDER_TOPIC.matcher(destination);
        return orderTopic.matches()
                && (staff || ownsOrder(authentication.getName(), orderTopic.group("orderId")));
    }

    private boolean ownsOrder(String username, String orderId) {
        try {
            getOrderQueryHandler.handle(new GetOrderQuery(orderId, new Requester(username, false)));
            return true;
        } catch (ResourceNotFoundException ex) {
            return false;
        }
    }

    private AbstractAuthenticationToken authenticate(Message<?> message, StompHeaderAccessor accessor) {
        String token = findToken(accessor);
        if (token == null) {
            throw new MessageDeliveryException(message, "An access token is required to connect");
        }
        try {
            return jwtAuthenticationConverter.convert(jwtDecoder.decode(token));
        } catch (JwtException ex) {
            throw new MessageDeliveryException(message, "The access token is invalid or expired");
        }
    }

    private String findToken(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null) {
            header = accessor.getFirstNativeHeader("authorization");
        }
        // some clients can only send the token as the WebSocket subprotocol
        if (header == null) {
            header = accessor.getFirstNativeHeader("sec-websocket-protocol");
        }
        if (header != null) {
            return header.startsWith("Bearer ") ? header.substring(7) : header;
        }
        // set by WebSocketHandshakeInterceptor
        Map<String, Object> attributes = accessor.getSessionAttributes();
        return attributes != null && attributes.get("authToken") instanceof String token ? token : null;
    }
}
