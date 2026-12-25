package com.example.inventory.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/** The order belongs to the seeded "customer"; the stranger is a freshly registered customer. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class CrossUserOrderAccessIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String ownerToken;
    private String strangerToken;
    private String orderId;

    @BeforeEach
    void ownerPlacesAnOrder() throws Exception {
        ownerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        strangerToken = TestAuthHelper.registerCustomer(mockMvc, objectMapper);
        orderId = TestAuthHelper.placeOrder(mockMvc, objectMapper, ownerToken);
    }

    @Test
    void strangerCannotPayForAnotherCustomersOrder() throws Exception {
        mockMvc.perform(post("/api/orders/{id}/payment", orderId)
                .header("Authorization", "Bearer " + strangerToken))
                .andExpect(status().isNotFound());

        expectStatusSeenByOwner("PENDING");
    }

    @Test
    void strangerCannotCancelAnotherCustomersOrder() throws Exception {
        mockMvc.perform(post("/api/orders/{id}/cancel", orderId)
                .header("Authorization", "Bearer " + strangerToken))
                .andExpect(status().isNotFound());

        expectStatusSeenByOwner("PENDING");
    }

    @Test
    void adminCanCancelACustomersOrder() throws Exception {
        String adminToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");

        mockMvc.perform(post("/api/orders/{id}/cancel", orderId)
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        expectStatusSeenByOwner("CANCELLED");
    }

    @Test
    void adminCanPayForACustomersOrder() throws Exception {
        String adminToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");

        mockMvc.perform(post("/api/orders/{id}/payment", orderId)
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        expectStatusSeenByOwner("PAID");
    }

    @Test
    void cancellingAMissingOrderReturnsNotFound() throws Exception {
        mockMvc.perform(post("/api/orders/{id}/cancel", "no-such-order")
                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void readingAMissingOrderReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/orders/{id}", "no-such-order")
                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/orders/status/{id}", "no-such-order")
                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNotFound());
    }

    private void expectStatusSeenByOwner(String expected) throws Exception {
        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expected));
    }
}
