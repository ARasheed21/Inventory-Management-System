package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/** Six products in the categories lighting (written in two ways), Furniture, audio and none. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/catalog-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class CatalogIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void customersSeeEachCategoryOnceInAlphabeticalOrder() throws Exception {
        JsonNode categories = getAsCustomer("/api/products/categories");

        assertThat(categories).extracting(JsonNode::asText)
                .usingElementComparator(String.CASE_INSENSITIVE_ORDER)
                .containsExactly("audio", "furniture", "lighting");
    }

    @Test
    void everyListedCategoryFindsItsProducts() throws Exception {
        assertThat(getAsCustomer("/api/products/categories")).isNotEmpty();
        for (JsonNode category : getAsCustomer("/api/products/categories")) {
            assertThat(getAsCustomer("/api/products?category=" + category.asText()).get("total").asInt())
                    .as(category.asText())
                    .isEqualTo("lighting".equalsIgnoreCase(category.asText()) ? 2 : 1);
        }
    }

    @Test
    void anEmptyCatalogHasNoCategories() throws Exception {
        jdbc.update("DELETE FROM products");

        assertThat(getAsCustomer("/api/products/categories")).isEmpty();
    }

    @Test
    void categoriesNeedALogin() throws Exception {
        mockMvc.perform(get("/api/products/categories")).andExpect(status().isUnauthorized());
    }

    @Test
    void pagesShowProductsWithTheSameNameExactlyOnce() throws Exception {
        jdbc.update("UPDATE products SET name = 'Same name'");

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            getAsCustomer("/api/products?size=2&page=" + page).get("content")
                    .forEach(product -> seen.add(product.get("id").asText()));
        }

        assertThat(seen).containsExactly("LAMP", "BULB", "CHAIR", "SOLD-OUT", "NO-CATEGORY", "BLANK-CATEGORY");
    }

    private JsonNode getAsCustomer(String address) throws Exception {
        String token = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        return objectMapper.readTree(mockMvc.perform(get(address).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }
}
