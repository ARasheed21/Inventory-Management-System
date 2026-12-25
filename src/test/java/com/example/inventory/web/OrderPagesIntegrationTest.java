package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.inventory.TestOrders;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.SKU;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManagerFactory;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql("/order-stock-test-data.sql")
class OrderPagesIntegrationTest {

    /** Not in the past, or the timeout job would cancel the pending orders. */
    private static final Instant START = Instant.now();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    /** Stored out of order: o2 is the oldest and o3 the newest. */
    @BeforeEach
    void storeOrders() {
        store("o1", "customer", 10, "PAID");
        store("o2", "customer", 0, "DELIVERED");
        store("o3", "customer", 40, "PENDING");
        store("o4", "someone", 30, "SHIPPED");
        store("o5", "someone", 20, "PAID");
    }

    @Test
    void customersSeeTheirOwnOrdersNewestFirst() throws Exception {
        assertPage(list("customer", "/api/orders"), 3, 0, 20, "o3", "o1", "o2");
        assertPage(list("customer", "/api/orders?customerId=someone"), 3, 0, 20, "o3", "o1", "o2");
    }

    @Test
    void aPageContinuesWhereTheLastOneEnded() throws Exception {
        assertPage(list("admin", "/api/orders?page=0&size=2"), 5, 0, 2, "o3", "o4");
        assertPage(list("admin", "/api/orders?page=1&size=2"), 5, 1, 2, "o5", "o1");
        assertPage(list("admin", "/api/orders?page=2&size=2"), 5, 2, 2, "o2");
        assertPage(list("admin", "/api/orders?page=3&size=2"), 5, 3, 2);
    }

    @Test
    void ordersPlacedAtTheSameMomentAreNotRepeatedOrSkipped() throws Exception {
        IntStream.range(0, 4).forEach(i -> store("same" + i, "twin", 60, "PENDING"));

        assertPage(list("admin", "/api/orders?customerId=twin&size=3"), 4, 0, 3, "same3", "same2", "same1");
        assertPage(list("admin", "/api/orders?customerId=twin&size=3&page=1"), 4, 1, 3, "same0");
    }

    @Test
    void adminsFilterByCustomerAndStatus() throws Exception {
        assertPage(list("admin", "/api/orders?customerId=someone"), 2, 0, 20, "o4", "o5");
        assertPage(list("admin", "/api/orders?status=paid"), 2, 0, 20, "o5", "o1");
        assertPage(list("admin", "/api/orders?status=PAID&customerId=someone"), 1, 0, 20, "o5");
        assertPage(list("admin", "/api/orders?status="), 5, 0, 20, "o3", "o4", "o5", "o1", "o2");
    }

    @Test
    void theQueueHoldsOpenWorkOldestFirst() throws Exception {
        assertPage(list("warehouse", "/api/fulfillment/orders"), 3, 0, 20, "o1", "o5", "o4");
        assertPage(list("warehouse", "/api/fulfillment/orders?page=1&size=2"), 3, 1, 2, "o4");
        assertPage(list("warehouse", "/api/fulfillment/orders?status=PAID"), 2, 0, 20, "o1", "o5");
        assertPage(list("warehouse", "/api/fulfillment/orders?status=DELIVERED"), 1, 0, 20, "o2");
        assertPage(list("warehouse", "/api/fulfillment/orders?status=PENDING"), 0, 0, 20);
    }

    @ParameterizedTest
    @ValueSource(strings = { "/api/orders", "/api/fulfillment/orders" })
    void anUnknownStatusIsRefused(String path) throws Exception {
        perform("admin", path + "?status=LOST").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unknown order status: LOST"));
    }

    @ParameterizedTest
    @CsvSource({ "page=-1&size=0, 0, 1", "size=101, 0, 100", "page=2147483647&size=100, 21474836, 100" })
    void valuesOutsideTheLimitsAreMovedToTheLimit(String query, int page, int size) throws Exception {
        JsonNode result = list("admin", "/api/orders?" + query);

        assertThat(result.get("page").asInt()).isEqualTo(page);
        assertThat(result.get("size").asInt()).isEqualTo(size);
        assertThat(result.get("total").asInt()).isEqualTo(5);
    }

    @Test
    void aLongPageNeedsNoMoreQueriesThanAShortOne() throws Exception {
        String admin = token("admin");
        long shortPage = countQueries(admin, 1);
        IntStream.range(0, 30).forEach(i -> store("many" + i, "customer", i, "PAID"));

        assertThat(countQueries(admin, 30)).isEqualTo(shortPage);
    }

    private long countQueries(String token, int size) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            mockMvc.perform(get("/api/orders?size=" + size).header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.content.length()").value(size))
                    .andExpect(jsonPath("$.content[0].items.length()").value(2));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private void store(String id, String customer, int minute, String status) {
        Order order = TestOrders.create(id, customer, List.of(item("LAMP"), item("DESK")),
                START.plusSeconds(minute * 60L));
        if (!status.equals("PENDING")) {
            order.pay();
        }
        if (status.equals("SHIPPED") || status.equals("DELIVERED")) {
            order.ship();
        }
        if (status.equals("DELIVERED")) {
            order.deliver();
        }
        orders.save(order);
    }

    private static OrderItem item(String productId) {
        return new OrderItem(productId, "Product", 1, Money.of("10.00", "USD"), SKU.of(productId));
    }

    private void assertPage(JsonNode page, int total, int number, int size, String... ids) {
        assertThat(page.get("content").findValuesAsText("id")).containsExactly(ids);
        assertThat(page.get("total").asInt()).isEqualTo(total);
        assertThat(page.get("page").asInt()).isEqualTo(number);
        assertThat(page.get("size").asInt()).isEqualTo(size);
    }

    private JsonNode list(String account, String path) throws Exception {
        return objectMapper.readTree(perform(account, path).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private ResultActions perform(String account, String path) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token(account)));
    }

    private String token(String account) throws Exception {
        return TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, account, account);
    }
}
