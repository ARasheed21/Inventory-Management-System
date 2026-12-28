package com.example.inventory.infrastructure.websocket;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Service
public class OrderWebSocketService {

    private final SimpMessagingTemplate messagingTemplate;

    public OrderWebSocketService(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    /** Tells whoever follows this order, and the staff, who follow all of them on one topic. */
    public void publishOrderUpdate(String orderId, Object payload) {
        publishToStaff(payload);
        messagingTemplate.convertAndSend("/topic/orders/" + orderId, payload);
    }

    public void publishToStaff(Object payload) {
        messagingTemplate.convertAndSend("/topic/orders", payload);
    }

    public void publishToUser(String username, Object payload) {
        // Send a private message to the user destination
        messagingTemplate.convertAndSendToUser(username, "/queue/orders", payload);
    }
}
