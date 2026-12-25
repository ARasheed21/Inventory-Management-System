package com.example.inventory.web;

import com.example.inventory.TestOrders;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public final class TestAuthHelper {

    private TestAuthHelper() {
    }

    public static String obtainAccessToken(MockMvc mockMvc, ObjectMapper objectMapper, String username, String password)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                .contentType("application/json")
                .content(String.format("{\"username\":\"%s\",\"password\":\"%s\"}", username,
                        password)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode payload = objectMapper.readTree(result.getResponse().getContentAsString());
        return payload.get("accessToken").asText();
    }

    /** Registers a new customer under a unique name and returns their access token. */
    public static String registerCustomer(MockMvc mockMvc, ObjectMapper objectMapper) throws Exception {
        String username = "user-" + java.util.UUID.randomUUID();
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType("application/json")
                .content(String.format(
                        "{\"username\":\"%s\",\"email\":\"%s@example.com\",\"password\":\"s3cret-pass\"}",
                        username, username)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    /** Places an order for one SKU-001, which the order-controller fixture provides, and returns its id. */
    public static String placeOrder(MockMvc mockMvc, ObjectMapper objectMapper, String accessToken) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + accessToken)
                .contentType("application/json")
                .content("{" + TestOrders.ADDRESS_JSON + ",\"customerId\":\"ignored\",\"items\":[{\"productId\":\"SKU-001\",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }
}
