package com.example.inventory.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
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
import org.springframework.web.socket.sockjs.client.SockJsClient;
import org.springframework.web.socket.sockjs.client.WebSocketTransport;

/** The order belongs to the seeded "customer"; the stranger is a freshly registered customer. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class WebSocketSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @LocalServerPort
    private int port;

    private final CompletableFuture<Throwable> connectionLost = new CompletableFuture<>();

    private String ownerToken;
    private String orderId;

    @BeforeEach
    void ownerPlacesAnOrder() throws Exception {
        ownerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        orderId = TestAuthHelper.placeOrder(mockMvc, objectMapper, ownerToken);
    }

    @Test
    void connectingWithoutATokenFails() {
        assertThrows(ExecutionException.class, () -> connect(null));
    }

    @Test
    void connectingWithARefreshTokenFails() throws Exception {
        String refreshToken = objectMapper.readTree(mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"customer\",\"password\":\"customer\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("refreshToken").asText();

        assertThrows(ExecutionException.class, () -> connect(refreshToken));
    }

    @Test
    void ownerReceivesTheirOrderTopic() throws Exception {
        BlockingQueue<Object> received = subscribe(connect(ownerToken), "/topic/orders/" + orderId);

        // SUBSCRIBE is processed asynchronously and the simple broker sends no receipt, so publish until seen
        Object update = null;
        for (int attempt = 0; attempt < 20 && update == null; attempt++) {
            publishOrderUpdate();
            update = received.poll(250, TimeUnit.MILLISECONDS);
        }

        assertNotNull(update, "Expected an update on the owner's order topic");
        assertEquals(orderId, ((Map<?, ?>) update).get("orderId"));
    }

    @Test
    void strangerIsDisconnectedInsteadOfReceivingAnotherCustomersOrder() throws Exception {
        String strangerToken = TestAuthHelper.registerCustomer(mockMvc, objectMapper);

        BlockingQueue<Object> received = subscribe(connect(strangerToken), "/topic/orders/" + orderId);

        assertNotNull(connectionLost.get(5, TimeUnit.SECONDS));
        publishOrderUpdate();
        assertNull(received.poll(500, TimeUnit.MILLISECONDS));
    }

    private void publishOrderUpdate() throws Exception {
        String adminToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");
        mockMvc.perform(post("/api/orders/{id}/notify-test", orderId)
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    private StompSession connect(String token) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(
                new SockJsClient(List.of(new WebSocketTransport(new StandardWebSocketClient()))));
        client.setMessageConverter(new MappingJackson2MessageConverter());
        StompHeaders headers = new StompHeaders();
        if (token != null) {
            headers.add("Authorization", "Bearer " + token);
        }
        return client.connectAsync("ws://localhost:" + port + "/api/ws", new WebSocketHttpHeaders(), headers,
                new StompSessionHandlerAdapter() {
                    @Override
                    public void handleTransportError(StompSession session, Throwable exception) {
                        connectionLost.complete(exception);
                    }
                }).get(5, TimeUnit.SECONDS);
    }

    private static BlockingQueue<Object> subscribe(StompSession session, String destination) {
        BlockingQueue<Object> received = new LinkedBlockingQueue<>();
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add(payload);
            }
        });
        return received;
    }
}
