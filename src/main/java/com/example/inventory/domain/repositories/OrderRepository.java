package com.example.inventory.domain.repositories;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.valueobjects.OrderStatus;

public interface OrderRepository {
    Order save(Order order);

    /** Saves changes to orders that are already stored, in one go. */
    void saveAll(List<Order> orders);

    Optional<Order> findById(String id);

    List<Order> findByIds(List<String> ids);

    /** One page of orders; a null customer id means all customers. */
    SearchResult search(String customerId, Set<OrderStatus> statuses, SortOrder sortOrder, int page, int size);

    /** Orders with a payment in progress get {@link com.example.inventory.domain.entities.Payment#EXTRA_TIME} more. */
    List<String> findExpiredPendingOrderIds(Instant now);

    void delete(String id);

    enum SortOrder {
        NEWEST_FIRST,
        OLDEST_FIRST
    }

    record SearchResult(List<Order> orders, long total, int page, int size) {
    }
}
