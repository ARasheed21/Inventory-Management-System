package com.example.inventory.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.example.inventory.domain.entities.CartItem;
import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.valueobjects.Address;
import com.example.inventory.domain.valueobjects.Money;
import com.example.inventory.domain.valueobjects.OrderItem;
import com.example.inventory.domain.valueobjects.SKU;

/** What the domain refuses to create, and when two amounts of money are the same. */
class DomainRulesTest {

    private static final Money PRICE = Money.of("10.00", "USD");
    private static final SKU SOME_SKU = SKU.of("SKU-1");
    private static final Address HOME = new Address("Main Street 1", "Springfield", null, null, "US", null, null);
    private static final List<OrderItem> ITEMS = List.of(new OrderItem("p-1", "Product", 1, PRICE, SOME_SKU));
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    static Stream<Arguments> invalidValues() {
        return Stream.of(
                refused("Amount must be non-negative", () -> Money.of("-0.01", "USD")),
                refused("Amount must be non-negative", () -> new Money((BigDecimal) null, "USD")),
                refused("Currency must be provided", () -> new Money("1.00", null)),
                refused("Currency must be provided", () -> new Money(BigDecimal.ONE, " ")),
                refused("SKU is required", () -> SKU.of(" ")),
                refused("Street is required", () -> new Address("", "Springfield", null, null, "US", null, null)),
                refused("City is required", () -> new Address("Main Street 1", null, null, null, "US", null, null)),
                refused("Country is required", () -> new Address("Main Street 1", "Springfield", null, null, " ", null, null)),
                refused("Product id is required", () -> new OrderItem(" ", "Product", 1, PRICE, SOME_SKU)),
                refused("Product name is required", () -> new OrderItem("p-1", " ", 1, PRICE, SOME_SKU)),
                refused("Quantity must be positive", () -> new OrderItem("p-1", "Product", 0, PRICE, SOME_SKU)),
                refused("Unit price is required", () -> new OrderItem("p-1", "Product", 1, null, SOME_SKU)),
                refused("SKU is required", () -> new OrderItem("p-1", "Product", 1, PRICE, null)),
                refused("Cart item id is required", () -> new CartItem(null, "c-1", "p-1", 1)),
                refused("Customer id is required", () -> new CartItem("i-1", "", "p-1", 1)),
                refused("Product id is required", () -> new CartItem("i-1", "c-1", null, 1)),
                refused("Quantity must be at least 1", () -> new CartItem("i-1", "c-1", "p-1", 1).withQuantity(0)),
                refused("Product id is required", () -> new Product("", "Lamp", null, PRICE, 1, 0)),
                refused("Product name is required", () -> new Product("p-1", " ", null, PRICE, 1, 0)),
                refused("Price is required", () -> new Product("p-1", "Lamp", null, null, 1, 0)),
                refused("Quantity in stock cannot be negative",
                        () -> new Product("p-1", "Lamp", null, PRICE, -1, 0)),
                refused("Quantity reserved cannot be negative",
                        () -> new Product("p-1", "Lamp", null, PRICE, 1, -1, 0, null)),
                refused("Order id is required", () -> new Order(" ", "c-1", ITEMS, HOME, NOW)),
                refused("Customer id is required", () -> new Order("o-1", null, ITEMS, HOME, NOW)),
                refused("At least one order item is required", () -> new Order("o-1", "c-1", List.of(), HOME, NOW)),
                refused("Shipping address is required", () -> new Order("o-1", "c-1", ITEMS, null, NOW)),
                refused("Created at is required", () -> new Order("o-1", "c-1", ITEMS, HOME, null)));
    }

    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("invalidValues")
    void invalidValuesAreRefused(String message, Executable creation) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, creation).getMessage());
    }

    @Test
    void amountsAreEqualWhateverTheirTrailingZeros() {
        assertEquals(new Money("10.5", "usd"), Money.of("10.50", "USD"));
        assertEquals(new Money("10.5", "USD").hashCode(), Money.of("10.50", "USD").hashCode());
        assertNotEquals(Money.of("10.50", "USD"), Money.of("10.51", "USD"));
        assertNotEquals(Money.of("10.50", "USD"), Money.of("10.50", "EUR"));
    }

    private static Arguments refused(String message, Executable creation) {
        return arguments(message, creation);
    }
}
