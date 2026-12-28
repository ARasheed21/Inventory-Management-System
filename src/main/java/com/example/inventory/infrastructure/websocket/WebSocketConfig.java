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

    /**
     * What the server offers to send and asks for, in milliseconds. It asks for none, so that a phone may sleep without
     * losing its connection. The first is also how often the broker looks whether one is due. Clients ask for one every
     * 5 or 10 seconds and give up after twice that, so an equal interval would come too late now and then.
     */
    private static final long[] HEARTBEATS = {4_000, 0};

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
