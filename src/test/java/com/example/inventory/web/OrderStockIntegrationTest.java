package com.example.inventory.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.inventory.TestOrders;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Starts with 10 units of LAMP and 2 of DESK, no orders, and buys as the seeded "customer". */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/order-stock-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrderStockIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String token;

    @BeforeEach
    void signIn() throws Exception {
        token = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
    }

    @Test
    void placingAnOrderReservesItsUnits() throws Exception {
        placeOrder(line("LAMP", 3));

        expectStock("LAMP", 10, 7);
    }

    @Test
    void payingTakesTheUnitsOffTheShelf() throws Exception {
        String orderId = placeOrder(line("LAMP", 3));

        changeOrder(orderId, "payment").andExpect(status().isOk());

        expectStock("LAMP", 7, 7);
    }

    @Test
    void cancellingGivesTheUnitsBackOnce() throws Exception {
        String orderId = placeOrder(line("LAMP", 3));

        changeOrder(orderId, "cancel").andExpect(status().isOk());
        changeOrder(orderId, "cancel").andExpect(status().isConflict());

        expectStock("LAMP", 10, 10);
    }

    @Test
    void unitsHeldByOneOrderCannotBeOrderedAgain() throws Exception {
        placeOrder(line("LAMP", 8));

        order(line("LAMP", 3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Insufficient inventory for product: LAMP"));

        expectStock("LAMP", 10, 2);
    }

    @Test
    void repeatedLinesForOneProductAreAddedUp() throws Exception {
        order(line("DESK", 2), line("DESK", 1)).andExpect(status().isConflict());
        order(line("DESK", Integer.MAX_VALUE), line("DESK", Integer.MAX_VALUE)).andExpect(status().isConflict());

        String orderId = placeOrder(line("DESK", 1), line("DESK", 1));

        expectStock("DESK", 2, 0);
        changeOrder(orderId, "payment").andExpect(status().isOk());
        expectStock("DESK", 0, 0);
    }

    @Test
    void anOrderThatCannotBeFilledCompletelyReservesNothing() throws Exception {
        order(line("DESK", 1), line("LAMP", 11)).andExpect(status().isConflict());
        order(line("DESK", 1), line("UNKNOWN", 1)).andExpect(status().isBadRequest());
        order(line("DESK", 1), "{\"quantity\":1}").andExpect(status().isBadRequest());

        expectStock("DESK", 2, 2);
        expectStock("LAMP", 10, 10);
    }

    private String placeOrder(String... lines) throws Exception {
        String body = order(lines).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asText();
    }

    private ResultActions order(String... lines) throws Exception {
        return mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{" + TestOrders.ADDRESS_JSON + ",\"customerId\":\"ignored\",\"items\":[" + String.join(",", lines) + "]}"));
    }

    private static String line(String productId, int quantity) {
        return "{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + "}";
    }

    private ResultActions changeOrder(String orderId, String action) throws Exception {
        return mockMvc.perform(post("/api/orders/{id}/" + action, orderId)
                .header("Authorization", "Bearer " + token));
    }

    private void expectStock(String productId, int inStock, int available) throws Exception {
        String body = mockMvc.perform(get("/api/products/{id}", productId)
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(inStock, objectMapper.readTree(body).get("quantityInStock").asInt(), "in stock");
        assertEquals(available, objectMapper.readTree(body).get("quantityAvailable").asInt(), "available");
    }
}
