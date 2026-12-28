package com.example.inventory.web;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import com.example.inventory.infrastructure.jobs.ReservationTimeoutJob;

/** A warehouse worker listens the way the staff dashboard does: over a plain WebSocket, from its address. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/order-stock-test-data.sql")
@Sql(scripts = "/order-controller-test-data.sql")
class StaffOrdersTopicIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ReservationTimeoutJob reservationTimeoutJob;

    @LocalServerPort
    private int port;

    private final CompletableFuture<StompHeaders> connected = new CompletableFuture<>();
    private final BlockingQueue<Map<?, ?>> received = new LinkedBlockingQueue<>();

    private StompSession session;

    @BeforeEach
    void aWorkerListens() throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.setOrigin("http://localhost:3000");
        StompHeaders connect = new StompHeaders();
        connect.add("Authorization", "Bearer " + tokenOf("warehouse"));
        session = client.connectAsync("ws://localhost:" + port + "/api/ws/websocket", handshake, connect,
                new StompSessionHandlerAdapter() {
                    @Override
                    public void afterConnected(StompSession session, StompHeaders headers) {
                        connected.complete(headers);
                    }
                }).get(5, TimeUnit.SECONDS);
        session.subscribe("/topic/orders", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((Map<?, ?>) payload);
            }
        });
        waitUntilSubscribed();
    }

    @AfterEach
    void theWorkerLeaves() {
        session.disconnect();
    }

    @Test
    void everyStepOfAnyOrderArrives() throws Exception {
        String orderId = placeOrder();
        assertReceived(orderId, "PENDING");

        change(orderId, "payment", "customer");
        assertReceived(orderId, "PAID");
        change(orderId, "ship", "warehouse");
        assertReceived(orderId, "SHIPPED");
        change(orderId, "deliver", "warehouse");
        assertReceived(orderId, "DELIVERED");
    }

    @Test
    void aCancellationArrives() throws Exception {
        String orderId = placeOrder();
        assertReceived(orderId, "PENDING");

        change(orderId, "cancel", "customer");

        assertReceived(orderId, "CANCELLED");
    }

    @Test
    @Sql(scripts = "/expired-reservation-test-data.sql")
    void anOrderThatWasNotPaidInTimeArrivesAsCancelled() throws Exception {
        reservationTimeoutJob.processExpiredReservations();

        assertReceived("ord-expired-1", "CANCELLED");
    }

    @Test
    void theServerPromisesHeartbeatsAndAsksForNone() throws Exception {
        // Without them, a client cannot tell a dead connection from a quiet warehouse
        assertArrayEquals(new long[] {4_000, 0}, connected.get(5, TimeUnit.SECONDS).getHeartbeat());
    }

    private void assertReceived(String orderId, String status) throws InterruptedException {
        assertEquals(Map.of("orderId", orderId, "status", status), received.poll(5, TimeUnit.SECONDS));
    }

    /** SUBSCRIBE is processed asynchronously and the simple broker sends no receipt, so send until one arrives. */
    private void waitUntilSubscribed() throws Exception {
        Map<?, ?> update = null;
        int sent = 0;
        while (update == null && sent < 20) {
            mockMvc.perform(post("/api/orders/{id}/notify-test", "any").header("Authorization",
                    "Bearer " + tokenOf("admin"))).andExpect(status().isOk());
            sent++;
            update = received.poll(250, TimeUnit.MILLISECONDS);
        }
        assertNotNull(update, "Nothing arrives on /topic/orders");
        // The ones that were only late
        while (received.poll(250, TimeUnit.MILLISECONDS) != null) {
            continue;
        }
    }

    private String placeOrder() throws Exception {
        return TestAuthHelper.placeOrder(mockMvc, objectMapper, tokenOf("customer"));
    }

    private void change(String orderId, String action, String username) throws Exception {
        mockMvc.perform(post("/api/orders/{id}/" + action, orderId)
                .header("Authorization", "Bearer " + tokenOf(username))).andExpect(status().isOk());
    }

    private String tokenOf(String username) throws Exception {
        return TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, username, username);
    }
}
