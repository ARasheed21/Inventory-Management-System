package com.example.inventory.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** SKU-001 starts at version 0 with 10 units, 3 of them reserved by a pending order. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/reserved-inventory-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ProductStockEditIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String token;

    @BeforeEach
    void signIn() throws Exception {
        token = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");
    }

    @Test
    void anEditKeepsTheReservedUnits() throws Exception {
        edit(20, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantityInStock").value(20))
                .andExpect(jsonPath("$.quantityAvailable").value(17))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void anEditFromAnOutdatedFormIsRefused() throws Exception {
        edit(20, 0L).andExpect(status().isOk());

        edit(10, 0L).andExpect(status().isConflict());

        expectStock(20, 17);
    }

    @Test
    void stockCannotDropBelowWhatIsReserved() throws Exception {
        edit(2, null).andExpect(status().isConflict());
        expectStock(10, 7);

        edit(3, null).andExpect(status().isOk());
        expectStock(3, 0);
    }

    @Test
    void theAuditHistoryShowsReservedUnits() throws Exception {
        edit(20, null).andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/audit/products/SKU-001").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].snapshot.quantityInStock").value(20))
                .andExpect(jsonPath("$.content[0].snapshot.quantityReserved").value(3));
    }

    private ResultActions edit(int quantityInStock, Long version) throws Exception {
        return mockMvc.perform(put("/api/inventory/products/SKU-001")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Widget", "price": "12.50", "currency": "USD", "quantityInStock": %d, "version": %s}
                        """.formatted(quantityInStock, version)));
    }

    private void expectStock(int inStock, int available) throws Exception {
        mockMvc.perform(get("/api/products/SKU-001").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.quantityInStock").value(inStock))
                .andExpect(jsonPath("$.quantityAvailable").value(available));
    }
}
