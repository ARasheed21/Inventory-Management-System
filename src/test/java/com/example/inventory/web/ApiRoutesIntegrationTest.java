package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiRoutesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @ParameterizedTest
    @ValueSource(strings = { "orders", "products", "cart", "inventory", "info", "admin/audit/products/SKU-001" })
    void aSecondApiPrefixLeadsNowhere(String route) throws Exception {
        String body = getAs("admin", "/api/api/" + route).andExpect(status().isNotFound()).andReturn().getResponse()
                .getContentAsString();

        assertThat(body).doesNotContain("Product not found");
    }

    @Test
    void infoIsPublic() throws Exception {
        mockMvc.perform(get("/api/info")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = { "/api/admin/audit/products/unknown", "/api/admin/audit/orders/unknown" })
    void onlyAdminsReachTheAuditHistory(String address) throws Exception {
        mockMvc.perform(get(address)).andExpect(status().isUnauthorized());
        getAs("customer", address).andExpect(status().isForbidden());
        getAs("warehouse", address).andExpect(status().isForbidden());
        assertThat(getAs("admin", address).andExpect(status().isNotFound()).andReturn().getResponse()
                .getContentAsString()).contains("not found: unknown");
    }

    @Test
    void theContractListsEachRouteOnceUnderTheApiBase() throws Exception {
        JsonNode contract = objectMapper.readTree(mockMvc.perform(get("/api/v3/api-docs"))
                .andReturn().getResponse().getContentAsString());
        List<String> paths = new ArrayList<>();
        contract.get("paths").fieldNames().forEachRemaining(paths::add);

        assertThat(contract.at("/servers/0/url").asText()).endsWith("/api");
        assertThat(paths).contains("/orders", "/products", "/cart", "/info", "/admin/audit/products/{id}")
                .noneMatch(path -> path.startsWith("/api"));
    }

    private ResultActions getAs(String username, String address) throws Exception {
        String token = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, username, username);
        return mockMvc.perform(get(address).header("Authorization", "Bearer " + token));
    }
}
