package com.example.inventory.application.handlers;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.domain.valueobjects.OrderItem;

/**
 * Moves the stock behind an order. Call it inside the transaction that changes the order, after saving an
 * order that already existed: whoever loses a race for the order then finds out before touching stock.
 * Products are always locked in id order, so that two orders for the same products cannot block each other.
 */
final class OrderStock {

    private OrderStock() {
    }

    static void reserve(ProductRepository productRepository, Order order) {
        quantities(List.of(order)).forEach((productId, quantity) -> productRepository
                .save(load(productRepository, productId).reserve(quantity)));
    }

    static void deduct(ProductRepository productRepository, Order order) {
        quantities(List.of(order)).forEach((productId, quantity) -> productRepository
                .save(load(productRepository, productId).deductReserved(quantity)));
    }

    /** A product that no longer exists has nothing to give back, and must not keep an order open. */
    static void release(ProductRepository productRepository, List<Order> orders) {
        quantities(orders).forEach((productId, quantity) -> productRepository.findByIdForUpdate(productId)
                .ifPresent(product -> productRepository.save(product.release(quantity))));
    }

    private static Product load(ProductRepository productRepository, String productId) {
        return productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new IllegalStateException("Product no longer exists: " + productId));
    }

    private static Map<String, Long> quantities(List<Order> orders) {
        return orders.stream().flatMap(order -> order.getItems().stream()).collect(Collectors.groupingBy(OrderItem::productId, TreeMap::new,
                Collectors.summingLong(OrderItem::quantity)));
    }
}
