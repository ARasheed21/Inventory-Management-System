package com.example.inventory.application.handlers;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.PlaceOrderCommand;
import com.example.inventory.application.dto.CreateOrderItemRequest;
import com.example.inventory.application.dto.CreateOrderRequest;
import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.SKU;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class PlaceOrderCommandHandler {
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final RetryingTransaction transaction;
    private final DomainEventPublisher eventPublisher;

    public PlaceOrderCommandHandler(OrderRepository orderRepository, ProductRepository productRepository,
            RetryingTransaction transaction, DomainEventPublisher eventPublisher) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.transaction = transaction;
        this.eventPublisher = eventPublisher;
    }

    public OrderResponse handle(PlaceOrderCommand command) {
        CreateOrderRequest request = command.request();
        validateRequest(request);
        return transaction.execute(() -> place(request));
    }

    private OrderResponse place(CreateOrderRequest request) {
        Map<String, Product> products = lockProducts(request);
        List<OrderItem> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (CreateOrderItemRequest itemRequest : request.items()) {
            Product product = products.get(itemRequest.productId());
            items.add(new OrderItem(product.getId(), itemRequest.quantity(), product.getPrice(),
                    SKU.of(product.getId())));
            total = total.add(product.getPrice().amount().multiply(BigDecimal.valueOf(itemRequest.quantity())));
        }

        Order order = Order.create(request.customerId(), items,
                new Address("Default Street", "Default City", "Default State", "00000", "US"));
        OrderStock.reserve(productRepository, order);
        orderRepository.save(order);
        eventPublisher.publishEventsOf(order);
        return new OrderResponse(order.getId(), order.getCustomerId(), order.getStatus().name(), total, "USD",
                order.getCreatedAt(), order.getReservedUntil());
    }

    /** In id order, like every other change to stock. */
    private Map<String, Product> lockProducts(CreateOrderRequest request) {
        Map<String, Product> products = new HashMap<>();
        request.items().stream().map(CreateOrderItemRequest::productId).distinct().sorted()
                .forEach(productId -> products.put(productId, productRepository.findByIdForUpdate(productId)
                        .orElseThrow(() -> new IllegalArgumentException("Product not found: " + productId))));
        return products;
    }

    private void validateRequest(CreateOrderRequest request) {
        if (request == null || request.customerId() == null || request.customerId().isBlank()) {
            throw new IllegalArgumentException("Customer id is required");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw new IllegalArgumentException("At least one order item is required");
        }
    }
}
