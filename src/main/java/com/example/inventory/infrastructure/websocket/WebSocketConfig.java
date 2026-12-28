package com.example.inventory.infrastructure.websocket;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    /** The server sends one every 10 seconds, and asks for none: a phone may sleep without losing its connection. */
    private static final long[] HEARTBEATS = {10_000, 0};

    private final StompJwtChannelInterceptor stompJwtChannelInterceptor;
    private final TaskScheduler messageBrokerTaskScheduler;

    @Value("${cors.allowed-origins}")
    private String allowedOrigins;

    /** The scheduler is lazy because the broker that this class configures brings it. */
    public WebSocketConfig(StompJwtChannelInterceptor stompJwtChannelInterceptor,
            @Lazy TaskScheduler messageBrokerTaskScheduler) {
        this.stompJwtChannelInterceptor = stompJwtChannelInterceptor;
        this.messageBrokerTaskScheduler = messageBrokerTaskScheduler;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        config.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(HEARTBEATS)
                .setTaskScheduler(messageBrokerTaskScheduler);
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .addInterceptors(new WebSocketHandshakeInterceptor())
                .setAllowedOrigins(allowedOrigins.split(","))
                .withSockJS();
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompJwtChannelInterceptor);
    }
}
