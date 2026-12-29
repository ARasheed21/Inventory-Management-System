package com.example.inventory.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import com.example.inventory.infrastructure.payments.FakePaymob;
import com.fasterxml.jackson.databind.ObjectMapper;

/** A development machine without keys for Paymob. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql("/order-controller-test-data.sql")
class SimulatedPaymentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void removePayments() {
        jdbc.update("DELETE FROM payments");
    }

    @Test
    void theSessionSaysToPayWithoutACheckout() throws Exception {
        String customer = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        String order = TestAuthHelper.placeOrder(mockMvc, objectMapper, customer);

        mockMvc.perform(post("/api/orders/" + order + "/payment-session").header("Authorization", "Bearer " + customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("SIMULATED"));
        mockMvc.perform(post("/api/orders/" + order + "/payment").header("Authorization", "Bearer " + customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));
    }

    @Test
    void noCallbackIsBelieved() throws Exception {
        var transaction = FakePaymob.transaction("1", 2000);

        mockMvc.perform(post("/api/payments/paymob/callback").queryParam("hmac", FakePaymob.signature(transaction))
                .content("{\"obj\":" + transaction + "}"))
                .andExpect(status().isUnauthorized());
    }
}
