package com.example.inventory;

import java.time.Instant;
import java.util.List;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.domain.valueobjects.OrderItem;

/** Orders for tests that do not care where they are delivered. */
public final class TestOrders {

    public static final Address ADDRESS = new Address("Tahrir 1", "Cairo", null, null, "EG", null, null);

    /** The same address as part of a request. */
    public static final String ADDRESS_JSON = "\"shippingAddress\":{\"street\":\"Tahrir 1\",\"city\":\"Cairo\","
            + "\"country\":\"EG\",\"recipientName\":\"Mona Ali\",\"phone\":\"+201001234567\"}";

    private TestOrders() {
    }

    public static Order create(String id, String customerId, List<OrderItem> items, Instant createdAt) {
        return new Order(id, customerId, items, ADDRESS, createdAt);
    }
}
