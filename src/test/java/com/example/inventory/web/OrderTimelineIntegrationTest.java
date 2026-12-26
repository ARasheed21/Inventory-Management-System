package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.inventory.infrastructure.jobs.ReservationTimeoutJob;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The order belongs to the seeded "customer" and holds one SKU-001 of the fixture. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql("/order-controller-test-data.sql")
class OrderTimelineIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ReservationTimeoutJob timeoutJob;

    private String customer;
    private String orderId;

    @BeforeEach
    void placeAnOrder() throws Exception {
        customer = login("customer");
        orderId = TestAuthHelper.placeOrder(mockMvc, objectMapper, customer);
    }

    @Test
    void theOwnerSeesEveryStepWithItsTime() throws Exception {
        assertThat(statusesSeenBy(customer)).containsExactly("PENDING");

        String warehouse = login("warehouse");
        change("payment", customer);
        change("ship", warehouse);
        change("deliver", warehouse);

        JsonNode timeline = timeline(customer);
        assertThat(statuses(timeline)).containsExactly("PENDING", "PAID", "SHIPPED", "DELIVERED");
        List<Instant> times = new ArrayList<>();
        timeline.forEach(step -> times.add(Instant.parse(step.get("at").asText())));
        assertThat(times).isSorted();
        assertThat(times.getFirst()).isEqualTo(Instant.parse(objectMapper.readTree(
                getAs(customer, "/api/orders/" + orderId).andReturn().getResponse().getContentAsString())
                .get("createdAt").asText()));
        assertThat(times.getLast()).isBetween(Instant.now().minusSeconds(60), Instant.now());
        // Who works in the warehouse is not the customer's business
        assertThat(timeline.toString()).doesNotContain("warehouse");
    }

    @Test
    void anExpiredOrderEndsCancelled() throws Exception {
        jdbc.update("UPDATE orders SET reserved_until = CURRENT_TIMESTAMP - INTERVAL '1' MINUTE"
                + " WHERE external_id = ?", orderId);

        timeoutJob.processExpiredReservations();

        assertThat(statusesSeenBy(customer)).containsExactly("PENDING", "CANCELLED");
    }

    @Test
    void adminsSeeItAndNobodyElse() throws Exception {
        assertThat(statusesSeenBy(login("admin"))).containsExactly("PENDING");

        String address = "/api/orders/" + orderId + "/timeline";
        getAs(TestAuthHelper.registerCustomer(mockMvc, objectMapper), address).andExpect(status().isNotFound());
        getAs(login("warehouse"), address).andExpect(status().isNotFound());
        getAs(customer, "/api/orders/no-such-order/timeline").andExpect(status().isNotFound());
        mockMvc.perform(get(address)).andExpect(status().isUnauthorized());
    }

    private String login(String username) throws Exception {
        return TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, username, username);
    }

    private void change(String action, String token) throws Exception {
        mockMvc.perform(post("/api/orders/" + orderId + "/" + action).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private ResultActions getAs(String token, String address) throws Exception {
        return mockMvc.perform(get(address).header("Authorization", "Bearer " + token));
    }

    private JsonNode timeline(String token) throws Exception {
        return objectMapper.readTree(getAs(token, "/api/orders/" + orderId + "/timeline").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private List<String> statusesSeenBy(String token) throws Exception {
        return statuses(timeline(token));
    }

    private static List<String> statuses(JsonNode timeline) {
        return timeline.findValuesAsText("status");
    }
}
