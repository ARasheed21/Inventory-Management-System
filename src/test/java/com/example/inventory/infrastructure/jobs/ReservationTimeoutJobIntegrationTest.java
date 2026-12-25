package com.example.inventory.infrastructure.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.inventory.TestOrders;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.OrderStatus;
import com.example.inventory.domain.valueobjects.SKU;

/** Starts with 10 units of LAMP and 2 of DESK, and no orders. */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/order-stock-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ReservationTimeoutJobIntegrationTest {

    private static final Instant TWENTY_MINUTES_AGO = Instant.now().minusSeconds(20 * 60);

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ReservationTimeoutJob job;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void anExpiredOrderGivesItsUnitsBack() {
        reserve("LAMP", 3);
        order("expired", "LAMP", 3, TWENTY_MINUTES_AGO);

        job.processExpiredReservations();

        assertEquals(OrderStatus.CANCELLED, statusOf("expired"));
        Product lamp = productRepository.findById("LAMP").orElseThrow();
        assertEquals(10, lamp.getQuantityInStock());
        assertEquals(10, lamp.available());
    }

    @Test
    void anOrderThatCannotBeReleasedDoesNotStopTheOthers() {
        order("broken", "DESK", 2, TWENTY_MINUTES_AGO); // nothing is reserved for it
        reserve("LAMP", 3);
        order("expired", "LAMP", 3, TWENTY_MINUTES_AGO);

        job.processExpiredReservations();

        assertEquals(OrderStatus.PENDING, statusOf("broken"));
        assertEquals(OrderStatus.CANCELLED, statusOf("expired"));
        assertEquals(10, productRepository.findById("LAMP").orElseThrow().available());
    }

    @Test
    void paidAndRecentOrdersAreLeftAlone() {
        reserve("LAMP", 3);
        order("recent", "LAMP", 3, Instant.now());
        Order paid = TestOrders.create("paid", "customer", List.of(item("DESK", 1)), TWENTY_MINUTES_AGO);
        paid.pay();
        orderRepository.save(paid);

        job.processExpiredReservations();

        assertEquals(OrderStatus.PENDING, statusOf("recent"));
        assertEquals(OrderStatus.PAID, statusOf("paid"));
        assertEquals(7, productRepository.findById("LAMP").orElseThrow().available());
    }

    /** The deadline is set by the database clock, so a time zone mix-up between it and the application fails here. */
    @Test
    void theDeadlineMeansTheSameTimeInTheDatabaseAndTheApplication() {
        reserve("LAMP", 2);
        order("over", "LAMP", 1, Instant.now());
        order("open", "LAMP", 1, TWENTY_MINUTES_AGO);
        jdbc.update("UPDATE orders SET reserved_until = CURRENT_TIMESTAMP - INTERVAL '1' MINUTE"
                + " WHERE external_id = 'over'");
        jdbc.update("UPDATE orders SET reserved_until = CURRENT_TIMESTAMP + INTERVAL '1' MINUTE"
                + " WHERE external_id = 'open'");

        job.processExpiredReservations();

        assertEquals(OrderStatus.CANCELLED, statusOf("over"));
        assertEquals(OrderStatus.PENDING, statusOf("open"));
    }

    private void reserve(String productId, int quantity) {
        productRepository.save(productRepository.findById(productId).orElseThrow().reserve(quantity));
    }

    private void order(String id, String productId, int quantity, Instant createdAt) {
        orderRepository.save(TestOrders.create(id, "customer", List.of(item(productId, quantity)), createdAt));
    }

    private static OrderItem item(String productId, int quantity) {
        return new OrderItem(productId, "Product", quantity, Money.of("10.00", "USD"), SKU.of(productId));
    }

    private OrderStatus statusOf(String orderId) {
        return orderRepository.findById(orderId).orElseThrow().getStatus();
    }
}
