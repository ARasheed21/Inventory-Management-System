package com.example.inventory.infrastructure.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.inventory.TestOrders;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.OrderStatus;
import com.example.inventory.domain.valueobjects.SKU;
import com.example.inventory.infrastructure.jobs.ReservationTimeoutJob;

@SpringBootTest
@ActiveProfiles("test")
class ReservationTimeoutBenchmarkTest {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ReservationTimeoutJob reservationTimeoutJob;

    @Test
    @Sql(scripts = "/reservation-benchmark-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    void shouldCancelOneThousandPendingOrdersWithinFiveSeconds() {
        IntStream.range(0, 1000).forEach(index -> {
            Order order = TestOrders.create(
                    "benchmark-order-" + index,
                    "customer-" + index,
                    List.of(new OrderItem("SKU-001", "Product", 1, Money.of("12.50", "USD"), SKU.of("SKU-001"))),
                    Instant.now().minusSeconds(20 * 60));
            orderRepository.save(order);
        });

        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> reservationTimeoutJob.processExpiredReservations());

        List<Order> orders = orderRepository.findByIds(
                IntStream.range(0, 1000).mapToObj(index -> "benchmark-order-" + index).toList());
        assertEquals(1000, orders.size());
        assertEquals(5000, productRepository.findById("SKU-001").orElseThrow().available());
        assertTrue(orders.stream().allMatch(order -> order.getStatus() == OrderStatus.CANCELLED));
    }
}
