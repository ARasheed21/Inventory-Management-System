package com.example.inventory.application;

import com.example.inventory.TestOrders;
import com.example.inventory.application.commands.CancelOrderCommand;
import com.example.inventory.application.commands.PlaceOrderCommand;
import com.example.inventory.application.commands.ProcessPaymentCommand;
import com.example.inventory.application.dto.CreateOrderItemRequest;
import com.example.inventory.application.dto.CreateOrderRequest;
import com.example.inventory.application.dto.InventoryItemResponse;
import com.example.inventory.application.dto.OrderResponse;
import com.example.inventory.application.handlers.CancelOrderCommandHandler;
import com.example.inventory.application.handlers.GetInventoryQueryHandler;
import com.example.inventory.application.handlers.GetOrderQueryHandler;
import com.example.inventory.application.handlers.PlaceOrderCommandHandler;
import com.example.inventory.application.handlers.ProcessPaymentCommandHandler;
import com.example.inventory.application.ports.DomainEventPublisher;
import com.example.inventory.application.queries.GetInventoryQuery;
import com.example.inventory.application.queries.GetOrderQuery;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.OrderStatus;
import com.example.inventory.domain.valueobjects.SKU;
import com.example.inventory.infrastructure.payments.SimulatedPaymentGateway;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class OrderApplicationHandlersTest {

    private final RetryingTransaction transaction = new RetryingTransaction(mock(PlatformTransactionManager.class));
    private final DomainEventPublisher eventPublisher = Order::clearDomainEvents;

    @Test
    void shouldCreatePendingOrderFromPlaceOrderCommand() {
        InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
        InMemoryProductRepository productRepository = new InMemoryProductRepository();
        PlaceOrderCommandHandler handler = new PlaceOrderCommandHandler(orderRepository, productRepository, transaction, eventPublisher);

        CreateOrderRequest request = new CreateOrderRequest(
                "customer-1",
                List.of(new CreateOrderItemRequest("product-1", 2)), TestOrders.ADDRESS);

        OrderResponse response = handler.handle(new PlaceOrderCommand(request));

        assertEquals(OrderStatus.PENDING.name(), response.status());
        assertEquals("customer-1", response.customerId());
        assertEquals(new BigDecimal("19.98"), response.totalAmount());
        assertEquals(1, orderRepository.savedOrders.size());
    }

    @Test
    void shouldMarkOrderAsPaid() {
        InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
        InMemoryProductRepository productRepository = new InMemoryProductRepository();
        PlaceOrderCommandHandler placeHandler = new PlaceOrderCommandHandler(orderRepository, productRepository, transaction, eventPublisher);
        ProcessPaymentCommandHandler paymentHandler = new ProcessPaymentCommandHandler(orderRepository,
                productRepository, transaction, eventPublisher, (orderId, customerId, reason) -> {
                }, new SimulatedPaymentGateway());

        OrderResponse created = placeHandler.handle(new PlaceOrderCommand(
                new CreateOrderRequest("c-1", List.of(new CreateOrderItemRequest("product-1", 1)), TestOrders.ADDRESS)));

        OrderResponse updated = paymentHandler.handle(new ProcessPaymentCommand(created.id(), new Requester("c-1", false)));

        assertEquals(OrderStatus.PAID.name(), updated.status());
    }

    @Test
    void shouldCancelPendingOrder() {
        InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
        InMemoryProductRepository productRepository = new InMemoryProductRepository();
        PlaceOrderCommandHandler placeHandler = new PlaceOrderCommandHandler(orderRepository, productRepository, transaction, eventPublisher);
        CancelOrderCommandHandler cancelHandler = new CancelOrderCommandHandler(orderRepository, productRepository, transaction, eventPublisher);

        OrderResponse created = placeHandler.handle(new PlaceOrderCommand(
                new CreateOrderRequest("c-1", List.of(new CreateOrderItemRequest("product-1", 1)), TestOrders.ADDRESS)));
        OrderResponse updated = cancelHandler.handle(new CancelOrderCommand(created.id(), new Requester("c-1", false)));

        assertEquals(OrderStatus.CANCELLED.name(), updated.status());
    }

    @Test
    void shouldQueryOrderAndInventory() {
        InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
        InMemoryProductRepository productRepository = new InMemoryProductRepository();
        PlaceOrderCommandHandler placeHandler = new PlaceOrderCommandHandler(orderRepository, productRepository, transaction, eventPublisher);
        GetOrderQueryHandler getOrderHandler = new GetOrderQueryHandler(orderRepository);
        GetInventoryQueryHandler inventoryHandler = new GetInventoryQueryHandler(productRepository);

        OrderResponse created = placeHandler.handle(new PlaceOrderCommand(
                new CreateOrderRequest("c-1", List.of(new CreateOrderItemRequest("product-1", 1)), TestOrders.ADDRESS)));

        OrderResponse orderResponse = getOrderHandler.handle(new GetOrderQuery(created.id(), new Requester("c-1", false)));
        InventoryItemResponse inventory = inventoryHandler.handle(new GetInventoryQuery());

        assertEquals(created.id(), orderResponse.id());
        assertEquals("product-1", inventory.productId());
        assertEquals(10, inventory.quantityInStock());
    }

    @Test
    void shouldRejectOrderWhenProductIsUnavailable() {
        InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
        InMemoryProductRepository productRepository = new InMemoryProductRepository();
        productRepository.products.clear();
        productRepository.products.add(new Product("product-1", "Widget", "desc", new Money("10.00", "USD"), 0, 1));
        PlaceOrderCommandHandler handler = new PlaceOrderCommandHandler(orderRepository, productRepository, transaction, eventPublisher);

        assertThrows(IllegalStateException.class, () -> handler.handle(new PlaceOrderCommand(
                new CreateOrderRequest("c-1", List.of(new CreateOrderItemRequest("product-1", 1)), TestOrders.ADDRESS))));
    }

    @Test
    void strangersPaymentOnAnExpiredOrderIsNotReportedToTheOwner() {
        InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
        orderRepository.save(TestOrders.create("order-expired", "owner",
                List.of(new OrderItem("product-1", "Product", 1, new Money("9.99", "USD"), SKU.of("product-1"))),
                Instant.now().minusSeconds(60 * 60)));
        InMemoryProductRepository productRepository = new InMemoryProductRepository();
        List<String> notified = new ArrayList<>();
        ProcessPaymentCommandHandler handler = new ProcessPaymentCommandHandler(orderRepository,
                productRepository, transaction, eventPublisher, (orderId, customerId, reason) -> notified.add(customerId),
                new SimulatedPaymentGateway());

        assertThrows(ResourceNotFoundException.class, () -> handler.handle(
                new ProcessPaymentCommand("order-expired", new Requester("stranger", false))));

        assertEquals(List.of(), notified);
    }

    @Test
    void requesterWithoutAUsernameOwnsNothing() {
        InMemoryOrderRepository orderRepository = new InMemoryOrderRepository();
        orderRepository.save(TestOrders.create("order-1", "owner",
                List.of(new OrderItem("product-1", "Product", 1, new Money("9.99", "USD"), SKU.of("product-1"))),
                Instant.now()));

        assertThrows(ResourceNotFoundException.class, () -> new GetOrderQueryHandler(orderRepository)
                .handle(new GetOrderQuery("order-1", new Requester(null, false))));
    }

    private static class InMemoryOrderRepository implements OrderRepository {
        private final List<Order> savedOrders = new ArrayList<>();

        @Override
        public Order save(Order order) {
            savedOrders.removeIf(existing -> existing.getId().equals(order.getId()));
            savedOrders.add(order);
            return order;
        }

        @Override
        public Optional<Order> findById(String id) {
            return savedOrders.stream().filter(order -> order.getId().equals(id)).findFirst();
        }

        @Override
        public void saveAll(List<Order> orders) {
            orders.forEach(this::save);
        }

        @Override
        public List<Order> findByIds(List<String> ids) {
            return savedOrders.stream().filter(order -> ids.contains(order.getId())).toList();
        }

        @Override
        public SearchResult search(String customerId, Set<OrderStatus> statuses, SortOrder sortOrder, int page,
                int size) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<String> findExpiredPendingOrderIds(Instant now) {
            return savedOrders.stream().filter(order -> order.isReservationExpired(now)).map(Order::getId).toList();
        }

        @Override
        public void delete(String id) {
            savedOrders.removeIf(order -> order.getId().equals(id));
        }
    }

    private static class InMemoryProductRepository implements ProductRepository {
        private final List<Product> products = new ArrayList<>(List.of(
                new Product("product-1", "Widget", "A sample widget", new Money("9.99", "USD"), 10, 1)));

        @Override
        public Optional<Product> findById(String id) {
            return products.stream().filter(product -> product.getId().equals(id)).findFirst();
        }

        @Override
        public Optional<Product> findByIdForUpdate(String id) {
            return findById(id);
        }

        @Override
        public List<Product> findAll() {
            return List.copyOf(products);
        }

        @Override
        public SearchResult search(String searchTerm, String category, int page, int size) {
            return new SearchResult(List.copyOf(products), products.size(), page, size);
        }

        @Override
        public List<String> findCategories() {
            return List.of();
        }

        @Override
        public Product save(Product product) {
            products.removeIf(existing -> existing.getId().equals(product.getId()));
            products.add(product);
            return product;
        }
    }
}
