package com.example.inventory.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.example.inventory.TestOrders;
import com.example.inventory.domain.repositories.CartRepository;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.infrastructure.persistence.jpa.OrderJpaEntityRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Buys as the seeded "customer", whose cart starts empty. There are 10 LAMP and 2 DESK in USD, 5 RUG in EUR,
 * and one LAMP in the cart of "warehouse".
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/cart-checkout-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class CartCheckoutIntegrationTest {

    private static final String ADDRESS = "{" + TestOrders.ADDRESS_JSON + "}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderJpaEntityRepository orderEntities;

    private String token;

    @BeforeEach
    void signIn() throws Exception {
        token = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, "customer", "customer");
    }

    @Test
    void checkoutOrdersTheWholeCartAndEmptiesIt() throws Exception {
        addToCart("LAMP", 3);
        addToCart("DESK", 1);

        checkOut(ADDRESS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.customerId").value("customer"))
                .andExpect(jsonPath("$.totalAmount").value(230.00))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].productName").value("Lamp"))
                .andExpect(jsonPath("$.items[0].quantity").value(3))
                .andExpect(jsonPath("$.shippingAddress.city").value("Cairo"));

        mockMvc.perform(get("/api/cart").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        assertEquals(3, reserved("LAMP"));
        assertEquals(1, cartRepository.findByCustomerId("warehouse").size());
    }

    @Test
    void anEmptyCartCannotBeCheckedOut() throws Exception {
        checkOut(ADDRESS)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The cart is empty"));
        assertEquals(0, orderEntities.count());
    }

    @Test
    void whenAProductIsShortTheCartStaysAndNothingIsReserved() throws Exception {
        addToCart("LAMP", 3);
        addToCart("DESK", 3);

        checkOut(ADDRESS).andExpect(status().isConflict());

        assertEquals(2, cartRepository.findByCustomerId("customer").size());
        assertEquals(0, reserved("LAMP"));
        assertEquals(0, orderEntities.count());
    }

    @Test
    void productsInDifferentCurrenciesCannotBeOrderedTogether() throws Exception {
        addToCart("LAMP", 1);
        addToCart("RUG", 1);

        checkOut(ADDRESS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("All items of an order must have the same currency"));
        assertEquals(2, cartRepository.findByCustomerId("customer").size());
    }

    @Test
    void anOrderKeepsTheCurrencyOfItsProducts() throws Exception {
        addToCart("RUG", 2);

        String body = checkOut(ADDRESS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andReturn().getResponse().getContentAsString();

        String id = objectMapper.readTree(body).get("id").asText();
        // Paying reads and saves the stored order once more.
        mockMvc.perform(post("/api/orders/{id}/payment", id).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders/{id}", id).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.totalAmount").value(160.00));
    }

    @Test
    void theAddressIsCheckedFirst() throws Exception {
        addToCart("LAMP", 1);

        checkOut("{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("shippingAddress is required"));
        checkOut("{\"shippingAddress\":{\"street\":\"Tahrir 1\",\"city\":\"Cairo\",\"country\":\"Egypt\"}}")
                .andExpect(status().isBadRequest());
        assertEquals(1, cartRepository.findByCustomerId("customer").size());
    }

    @Test
    void checkoutNeedsALogin() throws Exception {
        mockMvc.perform(post("/api/cart/checkout").contentType(MediaType.APPLICATION_JSON).content(ADDRESS))
                .andExpect(status().isUnauthorized());
    }

    /** A customer who taps twice, or tries again after a lost reply, must not get two orders. */
    @RepeatedTest(5)
    void checkingOutTwiceAtOnceMakesOneOrder() throws Exception {
        addToCart("LAMP", 2);
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> running = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                running.add(threads.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return checkOut(ADDRESS).andReturn().getResponse().getStatus();
                }));
            }
            for (Future<Integer> result : running) {
                statuses.add(result.get(30, TimeUnit.SECONDS));
            }
        } finally {
            threads.shutdownNow();
        }

        assertEquals(1, Collections.frequency(statuses, 201), statuses.toString());
        assertEquals(1, Collections.frequency(statuses, 409), statuses.toString());
        assertEquals(1, orderEntities.count());
        assertEquals(2, reserved("LAMP"));
    }

    @Test
    void anItemThatIsGoneOrForeignIsNotFound() throws Exception {
        for (String id : List.of("gone", "other-item")) {
            mockMvc.perform(put("/api/cart/{id}", id).header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":2}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Cart item not found: " + id));
            mockMvc.perform(delete("/api/cart/{id}", id).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound());
        }
        assertEquals(1, cartRepository.findByCustomerId("warehouse").size());
    }

    private void addToCart(String productId, int quantity) throws Exception {
        mockMvc.perform(post("/api/cart").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + "}"))
                .andExpect(status().isOk());
    }

    private ResultActions checkOut(String body) throws Exception {
        return mockMvc.perform(post("/api/cart/checkout").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long reserved(String productId) {
        return productRepository.findById(productId).orElseThrow().getQuantityReserved();
    }
}
