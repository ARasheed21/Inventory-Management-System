package com.example.inventory.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.infrastructure.persistence.jpa.OrderJpaEntityRepository;
import com.example.inventory.domain.repositories.ProductRepository;

/** The gate for real reservations: whatever the timing, no unit is sold twice. Starts with 10 LAMP and 2 DESK. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/order-stock-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ConcurrentOrdersIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderJpaEntityRepository orderEntities;

    private String token;

    @BeforeEach
    void signIn() throws Exception {
        token = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
    }

    @RepeatedTest(5)
    void twentyBuyersCannotTakeMoreThanTheTwoUnitsLeft() throws Exception {
        List<Integer> statuses = atOnce(Collections.nCopies(20, () -> order("DESK", 1)));

        assertEquals(2, Collections.frequency(statuses, 201), statuses.toString());
        assertEquals(18, Collections.frequency(statuses, 409), statuses.toString());
        assertEquals(2, orderEntities.count());
        assertStock("DESK", 2, 2);
    }

    /** Far more buyers than an order has attempts, so they must queue for the product instead of racing for it. */
    @RepeatedTest(5)
    void tenBuyersAreAllServedWhenThereIsEnough() throws Exception {
        List<Integer> statuses = atOnce(Collections.nCopies(10, () -> order("LAMP", 1)));

        assertEquals(Collections.nCopies(10, 201), statuses);
        assertStock("LAMP", 10, 10);
    }

    @RepeatedTest(5)
    void payingAndCancellingAtOnceHasOneWinner() throws Exception {
        String orderId = objectMapper.readTree(mockMvc.perform(post("/api/orders")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("LAMP", 3))).andReturn().getResponse().getContentAsString()).get("id").asText();

        List<Integer> statuses = atOnce(List.of(() -> change(orderId, "payment"), () -> change(orderId, "cancel")));

        assertEquals(1, Collections.frequency(statuses, 200), statuses.toString());
        assertEquals(1, Collections.frequency(statuses, 409), statuses.toString());
        boolean paid = statuses.get(0) == 200;
        assertEquals(paid ? "PAID" : "CANCELLED", orderRepository.findById(orderId).orElseThrow().getStatus().name());
        assertStock("LAMP", paid ? 7 : 10, 0);
    }

    /** The slower request must learn that the order is paid, not that its units are gone. */
    @RepeatedTest(5)
    void payingTwiceAtOncePaysOnceAndExplainsWhy() throws Exception {
        String orderId = objectMapper.readTree(perform("/api/orders", body("LAMP", 3)).getContentAsString())
                .get("id").asText();
        List<String> refusals = Collections.synchronizedList(new ArrayList<>());
        Callable<Integer> pay = () -> {
            MockHttpServletResponse response = perform("/api/orders/" + orderId + "/payment", "");
            if (response.getStatus() != 200) {
                refusals.add(objectMapper.readTree(response.getContentAsString()).get("message").asText());
            }
            return response.getStatus();
        };

        List<Integer> statuses = atOnce(List.of(pay, pay));

        assertEquals(1, Collections.frequency(statuses, 200), statuses.toString());
        assertEquals(List.of("cannot transition from PAID to PAID"), refusals);
        assertStock("LAMP", 7, 0);
    }

    @RepeatedTest(3)
    void ordersForTheSameProductsInOppositeOrderDoNotBlockEachOther() throws Exception {
        List<Integer> statuses = atOnce(List.of(() -> orderBoth("LAMP", "DESK"), () -> orderBoth("DESK", "LAMP")));

        assertEquals(List.of(201, 201), statuses);
        assertStock("LAMP", 10, 2);
        assertStock("DESK", 2, 2);
    }

    /** Runs the requests on their own threads, released together, and returns their statuses in order. */
    private static List<Integer> atOnce(List<Callable<Integer>> requests) throws Exception {
        CyclicBarrier start = new CyclicBarrier(requests.size());
        ExecutorService threads = Executors.newFixedThreadPool(requests.size());
        try {
            List<Future<Integer>> running = new ArrayList<>();
            for (Callable<Integer> request : requests) {
                running.add(threads.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return request.call();
                }));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : running) {
                statuses.add(result.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            threads.shutdownNow();
        }
    }

    private int order(String productId, int quantity) throws Exception {
        return send("/api/orders", body(productId, quantity));
    }

    private int orderBoth(String first, String second) throws Exception {
        return send("/api/orders", """
                {"customerId": "ignored",
                  "shippingAddress": {"street": "Tahrir 1", "city": "Cairo", "country": "EG", "recipientName": "Mona Ali", "phone": "+201001234567"}, "items": [
                  {"productId": "%s", "quantity": 1}, {"productId": "%s", "quantity": 1}]}
                """.formatted(first, second));
    }

    private int change(String orderId, String action) throws Exception {
        return send("/api/orders/" + orderId + "/" + action, "");
    }

    private int send(String path, String body) throws Exception {
        return perform(path, body).getStatus();
    }

    private MockHttpServletResponse perform(String path, String body) throws Exception {
        return mockMvc.perform(post(path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andReturn().getResponse();
    }

    private static String body(String productId, int quantity) {
        return """
                {"customerId": "ignored",
                  "shippingAddress": {"street": "Tahrir 1", "city": "Cairo", "country": "EG", "recipientName": "Mona Ali", "phone": "+201001234567"}, "items": [{"productId": "%s", "quantity": %d}]}
                """.formatted(productId, quantity);
    }

    private void assertStock(String productId, int inStock, int reserved) {
        Product product = productRepository.findById(productId).orElseThrow();
        assertEquals(inStock, product.getQuantityInStock());
        assertEquals(reserved, product.getQuantityReserved());
    }
}
