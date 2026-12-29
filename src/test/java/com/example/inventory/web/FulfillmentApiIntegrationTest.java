package com.example.inventory.web;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.inventory.TestOrders;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FulfillmentApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String createAndPayOrderAsCustomer() throws Exception {
        String customerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");

        String createdPayload = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "customerId": "customer-001",
                          "shippingAddress": {"street": "Tahrir 1", "city": "Cairo", "country": "EG", "recipientName": "Mona Ali", "phone": "+201001234567"},
                          "items": [
                            {
                              "productId": "SKU-001",
                              "quantity": 1
                            }
                          ]
                        }
                        """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String orderId = objectMapper.readTree(createdPayload).get("id").asText();

        mockMvc.perform(post("/api/orders/{id}/payment", orderId)
                .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk());

        return orderId;
    }

    @Test
    void fulfillmentOfUnknownOrderReturnsNotFound() throws Exception {
        String warehouseToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");

        mockMvc.perform(post("/api/orders/{id}/ship", "no-such-order")
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/orders/{id}/deliver", "no-such-order")
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void invalidFulfillmentTransitionsAreRejectedAsConflict() throws Exception {
        String warehouseToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");

        String customerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        String pendingOrderId = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "customerId": "customer-001",
                          "shippingAddress": {"street": "Tahrir 1", "city": "Cairo", "country": "EG", "recipientName": "Mona Ali", "phone": "+201001234567"},
                          "items": [
                            {
                              "productId": "SKU-001",
                              "quantity": 1
                            }
                          ]
                        }
                        """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String orderId = objectMapper.readTree(pendingOrderId).get("id").asText();

        mockMvc.perform(post("/api/orders/{id}/ship", orderId)
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/orders/{id}/deliver", orderId)
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isConflict());
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void customerAndAnonymousCannotShipOrders() throws Exception {
        String orderId = createAndPayOrderAsCustomer();
        String customerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");

        mockMvc.perform(post("/api/orders/{id}/ship", orderId)
                .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/orders/{id}/ship", orderId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void adminCanListPaidOrdersAcrossCustomers() throws Exception {
        String adminToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");
        String orderId = createAndPayOrderAsCustomer();

        String payload = mockMvc.perform(get("/api/orders")
                .param("status", "PAID")
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertTrue(objectMapper.readTree(payload).toString().contains(orderId),
                "Expected PAID order " + orderId + " in admin listing");
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void warehouseFulfillmentQueueListsCustomerPaidOrdersButBlocksCustomers() throws Exception {
        String warehouseToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");
        String customerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        String orderId = createAndPayOrderAsCustomer();

        String payload = mockMvc.perform(get("/api/fulfillment/orders")
                .param("status", "PAID")
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertTrue(objectMapper.readTree(payload).toString().contains(orderId),
                "Expected PAID order " + orderId + " in the fulfillment queue");

        mockMvc.perform(get("/api/fulfillment/orders")
                .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void warehouseCanShipPaidOrderThenDeliverIt() throws Exception {
        String warehouseToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");
        String orderId = createAndPayOrderAsCustomer();

        mockMvc.perform(post("/api/orders/{id}/ship", orderId)
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"));

        mockMvc.perform(post("/api/orders/{id}/deliver", orderId)
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void staffOpenACustomersOrderUntilItIsDelivered() throws Exception {
        String warehouseToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");
        String adminToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");
        String orderId = createAndPayOrderAsCustomer();

        openOrder(orderId, warehouseToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId))
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.shippingAddress.city").value("Cairo"))
                .andExpect(jsonPath("$.items[0].productId").value("SKU-001"));
        openOrder(orderId, adminToken).andExpect(status().isOk());

        for (String step : new String[] { "ship", "deliver" }) {
            mockMvc.perform(post("/api/orders/{id}/" + step, orderId)
                    .header("Authorization", "Bearer " + warehouseToken)).andExpect(status().isOk());
            openOrder(orderId, warehouseToken).andExpect(status().isOk());
        }
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void ordersThatWereNeverPaidAreNotFoundInFulfillment() throws Exception {
        String warehouseToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");
        String customerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        String orderId = objectMapper.readTree(mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + customerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerId\":\"ignored\",\"items\":[{\"productId\":\"SKU-001\",\"quantity\":1}],"
                        + TestOrders.ADDRESS_JSON + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        openOrder(orderId, warehouseToken).andExpect(status().isNotFound());

        mockMvc.perform(post("/api/orders/{id}/cancel", orderId)
                .header("Authorization", "Bearer " + customerToken)).andExpect(status().isOk());
        openOrder(orderId, warehouseToken).andExpect(status().isNotFound());

        openOrder("no-such-order", warehouseToken)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Order not found: no-such-order"));
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void customersCannotOpenOrdersThroughFulfillment() throws Exception {
        String customerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        String orderId = createAndPayOrderAsCustomer();

        openOrder(orderId, customerToken).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/fulfillment/orders/{id}", orderId)).andExpect(status().isUnauthorized());
    }

    private ResultActions openOrder(String orderId, String token) throws Exception {
        return mockMvc.perform(get("/api/fulfillment/orders/{id}", orderId).header("Authorization", "Bearer " + token));
    }
}
