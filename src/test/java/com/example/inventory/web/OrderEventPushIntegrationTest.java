package com.example.inventory.web;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.SKU;
import com.example.inventory.infrastructure.jobs.ReservationTimeoutJob;
import com.example.inventory.infrastructure.websocket.OrderWebSocketService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderEventPushIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RetryingTransaction transaction;

    @Autowired
    private DomainEventPublisher eventPublisher;

    @Autowired
    private ReservationTimeoutJob reservationTimeoutJob;

    @MockitoBean
    private OrderWebSocketService webSocket;

    @Test
    @Sql(scripts = "/order-stock-test-data.sql")
    @Sql(scripts = "/order-controller-test-data.sql")
    void eachStepOfAnOrderIsPushedOnceToItsTopic() throws Exception {
        String orderId = placeOrder();
        verify(webSocket).publishToStaff(Map.of("orderId", orderId, "status", "PENDING"));

        change(orderId, "payment", "customer").andExpect(status().isOk());
        change(orderId, "ship", "warehouse").andExpect(status().isOk());
        change(orderId, "deliver", "warehouse").andExpect(status().isOk());

        verify(webSocket).publishOrderUpdate(orderId, Map.of("orderId", orderId, "status", "PAID"));
        verify(webSocket).publishOrderUpdate(orderId, Map.of("orderId", orderId, "status", "SHIPPED"));
        verify(webSocket).publishOrderUpdate(orderId, Map.of("orderId", orderId, "status", "DELIVERED"));
        verifyNoMoreInteractions(webSocket);
    }

    @Test
    @Sql(scripts = "/order-stock-test-data.sql")
    @Sql(scripts = "/order-controller-test-data.sql")
    void aCancellationIsPushedToTheOrderTopic() throws Exception {
        String orderId = placeOrder();
        verify(webSocket).publishToStaff(Map.of("orderId", orderId, "status", "PENDING"));

        change(orderId, "cancel", "customer").andExpect(status().isOk());

        verify(webSocket).publishOrderUpdate(orderId, Map.of("orderId", orderId, "status", "CANCELLED"));
        verifyNoMoreInteractions(webSocket);
    }

    @Test
    @Sql(scripts = "/expired-reservation-test-data.sql")
    void anExpiredReservationIsPushedToItsOwnerAndTheStaff() {
        reservationTimeoutJob.processExpiredReservations();

        verify(webSocket).publishToUser("customer",
                Map.of("orderId", "ord-expired-1", "status", "RESERVATION_EXPIRED"));
        verify(webSocket).publishToStaff(Map.of("orderId", "ord-expired-1", "status", "CANCELLED"));
        verifyNoMoreInteractions(webSocket);
    }

    @Test
    void nothingIsPushedWhenTheChangeIsRolledBack() {
        Order order = Order.create("customer",
                List.of(new OrderItem("LAMP", "Product", 1, Money.of("10.00", "USD"), SKU.of("LAMP"))),
                new com.example.inventory.domain.valueobjects.Address("Street", "City", "State", "00000", "US", null, null));
        order.pay();

        assertThrows(IllegalArgumentException.class, () -> transaction.execute(() -> {
            eventPublisher.publishEventsOf(order);
            throw new IllegalArgumentException("fails after publishing");
        }));

        verifyNoInteractions(webSocket);
    }

    @Test
    @Sql(scripts = "/order-stock-test-data.sql")
    @Sql(scripts = "/order-controller-test-data.sql")
    void aFailingPushDoesNotFailThePayment() throws Exception {
        String orderId = placeOrder();
        doThrow(new IllegalStateException("broker is down")).when(webSocket).publishOrderUpdate(any(), any());

        change(orderId, "payment", "customer").andExpect(status().isOk());
    }

    private String placeOrder() throws Exception {
        return TestAuthHelper.placeOrder(mockMvc, objectMapper, tokenOf("customer"));
    }

    private org.springframework.test.web.servlet.ResultActions change(String orderId, String action, String username)
            throws Exception {
        return mockMvc.perform(post("/api/orders/{id}/" + action, orderId)
                .header("Authorization", "Bearer " + tokenOf(username)));
    }

    private String tokenOf(String username) throws Exception {
        return TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, username, username);
    }
}
