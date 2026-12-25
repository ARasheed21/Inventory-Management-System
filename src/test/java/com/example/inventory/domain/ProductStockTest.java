package com.example.inventory.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.valueobjects.Money;

class ProductStockTest {

    @Test
    void reservingHoldsUnitsWithoutChangingTheShelfCount() {
        assertStock(product(10, 0).reserve(3), 10, 3, 7);
    }

    @Test
    void deductingTakesReservedUnitsOffTheShelf() {
        assertStock(product(10, 3).deductReserved(3), 7, 0, 7);
    }

    @Test
    void releasingMakesUnitsAvailableAgain() {
        assertStock(product(10, 3).release(3), 10, 0, 10);
    }

    @Test
    void theLastAvailableUnitCanBeReserved() {
        assertStock(product(10, 9).reserve(1), 10, 10, 0);
    }

    @Test
    void reservingMoreThanIsAvailableIsRefused() {
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> product(10, 3).reserve(8));

        assertEquals("Insufficient inventory for product: SKU-001", error.getMessage());
    }

    @Test
    void aQuantityBeyondTheIntRangeIsRefusedInsteadOfWrappingAround() {
        assertThrows(IllegalStateException.class, () -> product(10, 3).reserve(1L << 32));
    }

    @Test
    void releasingOrDeductingMoreThanIsReservedIsRefused() {
        assertThrows(IllegalStateException.class, () -> product(10, 3).release(4));
        assertThrows(IllegalStateException.class, () -> product(10, 3).deductReserved(4));
    }

    @ParameterizedTest
    @ValueSource(longs = { 0, -1 })
    void quantitiesMustBePositive(long quantity) {
        assertThrows(IllegalArgumentException.class, () -> product(10, 3).reserve(quantity));
        assertThrows(IllegalArgumentException.class, () -> product(10, 3).release(quantity));
        assertThrows(IllegalArgumentException.class, () -> product(10, 3).deductReserved(quantity));
    }

    @Test
    void aProductThatWasAlreadyOversoldHasNothingAvailable() {
        Product oversold = product(3, 5);

        assertEquals(0, oversold.available());
        assertThrows(IllegalStateException.class, () -> oversold.reserve(1));
        assertThrows(IllegalStateException.class, () -> oversold.deductReserved(4));
    }

    @Test
    void anOversoldProductCanBeRestockedStepByStep() {
        Money price = Money.of("12.50", "USD");

        assertEquals(4, product(3, 5).withDetails("Widget", null, price, 4, null).getQuantityInStock());
        assertThrows(IllegalStateException.class, () -> product(3, 5).withDetails("Widget", null, price, 2, null));
    }

    private static Product product(int inStock, int reserved) {
        return new Product("SKU-001", "Widget", "A widget", Money.of("12.50", "USD"), inStock, reserved, 4L, "tools");
    }

    private static void assertStock(Product product, int inStock, int reserved, int available) {
        assertAll(
                () -> assertEquals(inStock, product.getQuantityInStock()),
                () -> assertEquals(reserved, product.getQuantityReserved()),
                () -> assertEquals(available, product.available()),
                () -> assertEquals(4L, product.getVersion()),
                () -> assertEquals("tools", product.getCategory()));
    }
}
