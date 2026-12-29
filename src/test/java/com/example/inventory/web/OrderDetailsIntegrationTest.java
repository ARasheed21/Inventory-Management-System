package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** What an order says about itself: where it goes and what is in it. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql("/order-stock-test-data.sql")
class OrderDetailsIntegrationTest {

    private static final String ADDRESS = """
            {"street":"Tahrir 1","city":"Cairo","state":"Cairo Governorate","postalCode":"11511","country":"EG",
            "recipientName":"Mona Ali","phone":"+201001234567"}""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private String customer;
    private String warehouse;

    @BeforeEach
    void login() throws Exception {
        customer = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
        warehouse = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "warehouse", "warehouse");
    }

    @Test
    void anOrderKeepsItsAddressAndItems() throws Exception {
        JsonNode placed = json(place(ADDRESS).andExpect(status().isCreated()));

        assertDetails(placed);
        assertDetails(json(mockMvc.perform(get("/api/orders/" + placed.get("id").asText())
                .header("Authorization", "Bearer " + customer))));
    }

    @Test
    void theWarehouseSeesWhereAPaidOrderGoes() throws Exception {
        String id = json(place(ADDRESS)).get("id").asText();
        assertDetails(json(mockMvc.perform(post("/api/orders/" + id + "/payment")
                .header("Authorization", "Bearer " + customer))));

        JsonNode queue = json(mockMvc.perform(get("/api/fulfillment/orders")
                .header("Authorization", "Bearer " + warehouse)));

        assertDetails(queue.findParents("shippingAddress").getFirst());
    }

    @Test
    void renamingAProductDoesNotRewriteOldOrders() throws Exception {
        String id = json(place(ADDRESS)).get("id").asText();
        String admin = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "admin", "admin");

        mockMvc.perform(put("/api/inventory/products/LAMP").header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Torch\",\"price\":99,\"currency\":\"USD\",\"quantityInStock\":10}"))
                .andExpect(status().isOk());

        assertDetails(json(mockMvc.perform(get("/api/orders/" + id).header("Authorization", "Bearer " + customer))));
    }

    @Test
    void stateAndPostalCodeAreOptional() throws Exception {
        place("""
                {"street":"Tahrir 1","city":"Cairo","country":"EG","recipientName":"Mona Ali","phone":"+201001234567"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shippingAddress.state").doesNotExist())
                .andExpect(jsonPath("$.shippingAddress.postalCode").doesNotExist())
                .andExpect(jsonPath("$.shippingAddress.city").value("Cairo"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "recipientName", "phone" })
    void aNewOrderNeedsARecipient(String field) throws Exception {
        ObjectNode address = (ObjectNode) objectMapper.readTree(ADDRESS);
        address.remove(field);

        place(address.toString()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(field + " is required"));
    }

    /** Nobody was asked for a name and a phone number before. */
    @Test
    void anOlderOrderWithoutARecipientCanStillBeRead() throws Exception {
        String id = json(place(ADDRESS)).get("id").asText();
        jdbc.update("UPDATE orders SET shipping_recipient_name = NULL, shipping_phone = NULL WHERE external_id = ?",
                id);

        mockMvc.perform(get("/api/orders/" + id).header("Authorization", "Bearer " + customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shippingAddress.recipientName").doesNotExist())
                .andExpect(jsonPath("$.shippingAddress.phone").doesNotExist());
    }

    @Test
    void anOrderWithoutAnAddressIsRefused() throws Exception {
        place("null").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("shippingAddress")));
    }

    @ParameterizedTest
    @CsvSource({ "street,''", "city,' '", "country,''", "country,Egypt", "country,eg",
            "recipientName,' '", "phone,''", "phone,12345", "phone,call me", "phone,+2010012345678901" })
    void anAddressWithAnInvalidFieldIsRefused(String field, String value) throws Exception {
        assertRefused(field, value);
    }

    @ParameterizedTest
    @CsvSource({ "street", "city", "state", "postalCode", "recipientName" })
    void anAddressThatDoesNotFitTheDatabaseIsRefused(String field) throws Exception {
        assertRefused(field, "x".repeat(256));
        assertRefused(field, "Cairo\u0000");
    }

    private void assertRefused(String field, String value) throws Exception {
        ObjectNode address = (ObjectNode) objectMapper.readTree(ADDRESS);
        address.put(field, value);

        place(address.toString()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(field)));
    }

    private ResultActions place(String address) throws Exception {
        return mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + customer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerId\":\"ignored\",\"items\":[{\"productId\":\"LAMP\",\"quantity\":2}],"
                        + "\"shippingAddress\":" + address + "}"));
    }

    private void assertDetails(JsonNode order) throws Exception {
        assertThat(order.get("shippingAddress")).isEqualTo(objectMapper.readTree(ADDRESS));
        assertThat(order.get("items")).hasSize(1);
        JsonNode item = order.get("items").get(0);
        assertThat(item.get("productId").asText()).isEqualTo("LAMP");
        assertThat(item.get("productName").asText()).isEqualTo("Lamp");
        assertThat(item.get("sku").asText()).isEqualTo("LAMP");
        assertThat(item.get("quantity").asInt()).isEqualTo(2);
        assertThat(item.get("unitPrice").decimalValue()).isEqualByComparingTo("10.00");
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
