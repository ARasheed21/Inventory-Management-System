package com.example.inventory.domain.repositories;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.example.inventory.domain.entities.Order;

public interface OrderRepository {
    Order save(Order order);

    /** Saves changes to orders that are already stored, in one go. */
    void saveAll(List<Order> orders);

    Optional<Order> findById(String id);

    List<Order> findByIds(List<String> ids);

    List<Order> findByCustomerId(String customerId);

    List<Order> findAll();

    List<String> findExpiredPendingOrderIds(Instant now);

    void delete(String id);
}
