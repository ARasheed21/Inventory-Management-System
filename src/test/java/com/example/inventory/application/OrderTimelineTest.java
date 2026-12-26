package com.example.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.example.inventory.TestOrders;
import com.example.inventory.application.dto.OrderTimelineEntry;
import com.example.inventory.application.handlers.GetOrderTimelineQueryHandler;
import com.example.inventory.application.queries.GetOrderTimelineQuery;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.OrderStatus;
import com.example.inventory.domain.valueobjects.SKU;

class OrderTimelineTest {

    private static final Instant PLACED = Instant.parse("2026-12-26T10:00:00Z");
    private static final Requester OWNER = new Requester("alice", false);

    private final List<OrderItem> items = List.of(
            new OrderItem("LAMP", "Lamp", 1, Money.of("10.00", "USD"), SKU.of("LAMP")));

    @Test
    void startsWhenTheOrderWasPlacedAndKeepsTheFirstTimeOfEachStatus() {
        List<OrderTimelineEntry> timeline = timelineOf(order(OrderStatus.SHIPPED, 9), List.of(
                entry(OrderStatus.PENDING, 1), entry(OrderStatus.PAID, 5), entry(OrderStatus.PAID, 6),
                entry(OrderStatus.SHIPPED, 9)));

        assertThat(timeline).containsExactly(entry(OrderStatus.PENDING, 0), entry(OrderStatus.PAID, 5),
                entry(OrderStatus.SHIPPED, 9));
    }

    @Test
    void anOrderWithoutAHistoryShowsWhereItStands() {
        assertThat(timelineOf(order(OrderStatus.CANCELLED, 15), List.of()))
                .containsExactly(entry(OrderStatus.PENDING, 0), entry(OrderStatus.CANCELLED, 15));
        assertThat(timelineOf(order(OrderStatus.PENDING, 0), List.of()))
                .containsExactly(entry(OrderStatus.PENDING, 0));
    }

    @Test
    void aChangeSavedAfterTheOrderWasReadIsNotUndone() {
        assertThat(timelineOf(order(OrderStatus.PENDING, 0),
                List.of(entry(OrderStatus.PENDING, 0), entry(OrderStatus.PAID, 5))))
                .containsExactly(entry(OrderStatus.PENDING, 0), entry(OrderStatus.PAID, 5));
    }

    @Test
    void onlyTheOwnerAndAdminsSeeIt() {
        GetOrderTimelineQueryHandler handler = handler(order(OrderStatus.PENDING, 0), List.of());

        assertThat(handler.handle(new GetOrderTimelineQuery("o-1", new Requester("root", true)))).hasSize(1);
        assertThatThrownBy(() -> handler.handle(new GetOrderTimelineQuery("o-1", new Requester("bob", false))))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static List<OrderTimelineEntry> timelineOf(Order order, List<OrderTimelineEntry> history) {
        return handler(order, history).handle(new GetOrderTimelineQuery("o-1", OWNER));
    }

    private static GetOrderTimelineQueryHandler handler(Order order, List<OrderTimelineEntry> history) {
        OrderRepository orders = mock(OrderRepository.class);
        when(orders.findById("o-1")).thenReturn(Optional.of(order));
        return new GetOrderTimelineQueryHandler(orders, orderId -> history);
    }

    private Order order(OrderStatus status, int minutes) {
        return Order.restore("o-1", "alice", items, TestOrders.ADDRESS, status, PLACED, at(minutes), at(15), 0);
    }

    private static OrderTimelineEntry entry(OrderStatus status, int minutes) {
        return new OrderTimelineEntry(status, at(minutes));
    }

    private static Instant at(int minutes) {
        return PLACED.plusSeconds(minutes * 60L);
    }
}
