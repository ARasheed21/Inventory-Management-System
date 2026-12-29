package com.example.inventory.web;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
class AuditHistoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @Sql(scripts = "/reserved-inventory-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void customersAndWarehouseAreDeniedAuditAccessButReservedReportAllowsWarehouse() throws Exception {
        String customerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        String warehouseToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");

        mockMvc.perform(get("/api/admin/audit/orders/ord-res-1")
                .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/audit/orders/ord-res-1")
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/inventory/reserved")
                .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/inventory/reserved")
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isOk());
    }

    @Test
    @Sql(scripts = "/order-controller-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void orderAuditHistoryTracksStatusTransitions() throws Exception {
        String customerToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        String adminToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");
        String warehouseToken = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");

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
        mockMvc.perform(post("/api/orders/{id}/ship", orderId)
                .header("Authorization", "Bearer " + warehouseToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/audit/orders/{id}", orderId)
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].snapshot.status").value("PENDING"))
                .andExpect(jsonPath("$[1].snapshot.status").value("PAID"))
                .andExpect(jsonPath("$[2].snapshot.status").value("SHIPPED"))
                .andExpect(jsonPath("$[0].author").value("customer"))
                .andExpect(jsonPath("$[1].author").value("customer"))
                .andExpect(jsonPath("$[2].author").value("warehouse"))
                .andExpect(jsonPath("$[0].previous").value(nullValue()))
                .andExpect(jsonPath("$[1].previous.status").value("PENDING"))
                .andExpect(jsonPath("$[2].previous.status").value("PAID"));
    }

    @Test
    void productHistoryHasPagesThatStartWithTheNewestChange() throws Exception {
        String productId = createProductWithUnits(1);
        changeUnits(productId, 2);
        changeUnits(productId, 3);

        history(productId, "?page=0&size=2")
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.content[*].snapshot.quantityInStock").value(contains(3, 2)))
                .andExpect(jsonPath("$.content[*].revisionType").value(contains("MOD", "MOD")))
                .andExpect(jsonPath("$.content[0].author").value("admin"));
        history(productId, "?page=1&size=2")
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.content[*].snapshot.quantityInStock").value(contains(1)))
                .andExpect(jsonPath("$.content[0].revisionType").value("ADD"));
        history(productId, "?page=2&size=2")
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void everyChangeOfAProductComesWithTheValuesBeforeIt() throws Exception {
        String productId = createProductWithUnits(1);
        changeUnits(productId, 2);
        changeUnits(productId, 3);

        // The value before the last change of a page is on the next page
        history(productId, "?page=0&size=2")
                .andExpect(jsonPath("$.content[0].previous.quantityInStock").value(2))
                .andExpect(jsonPath("$.content[1].previous.quantityInStock").value(1));
        history(productId, "?page=1&size=2")
                .andExpect(jsonPath("$.content[0].previous").value(nullValue()));
    }

    @Test
    void productHistoryShowsAChangedDescription() throws Exception {
        String productId = createProductWithUnits(1);
        changeProduct(productId, "Now with a description", 1);

        history(productId, "")
                .andExpect(jsonPath("$.content[0].previous.description").value("Audited product"))
                .andExpect(jsonPath("$.content[0].snapshot.description").value("Now with a description"));
    }

    @ParameterizedTest
    @CsvSource({ "'', 0, 20", "?page=-1&size=0, 0, 1", "?size=1000, 0, 100",
            "?page=2147483647&size=100, 21474836, 100" })
    void aPageOutsideTheLimitsIsMovedInside(String query, int page, int size) throws Exception {
        String productId = createProductWithUnits(1);

        history(productId, query)
                .andExpect(jsonPath("$.page").value(page))
                .andExpect(jsonPath("$.size").value(size))
                .andExpect(jsonPath("$.total").value(1));
    }

    private ResultActions history(String productId, String query) throws Exception {
        return mockMvc.perform(get("/api/admin/audit/products/" + productId + query)
                .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk());
    }

    private String createProductWithUnits(int units) throws Exception {
        String created = mockMvc.perform(post("/api/inventory/products")
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(product("Audited product", units)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(created).get("id").asText();
    }

    private void changeUnits(String productId, int units) throws Exception {
        changeProduct(productId, "Audited product", units);
    }

    private void changeProduct(String productId, String description, int units) throws Exception {
        mockMvc.perform(put("/api/inventory/products/{id}", productId)
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(product(description, units)))
                .andExpect(status().isOk());
    }

    private static String product(String description, int units) {
        return """
                {"name": "Audit Widget", "description": "%s", "price": "5.00", "currency": "USD", "quantityInStock": %d}
                """.formatted(description, units);
    }

    private String adminToken() throws Exception {
        return TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");
    }
}
