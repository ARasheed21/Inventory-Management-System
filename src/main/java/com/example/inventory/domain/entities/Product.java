package com.example.inventory.domain.entities;

import com.example.inventory.domain.valueobjects.Money;

public class Product {
    private final String id;
    private final String name;
    private final String description;
    private final Money price;
    private final int quantityInStock;
    private final int quantityReserved;
    private final long version;
    private final String category;

    public Product(String id, String name, String description, Money price, int quantityInStock, long version) {
        this(id, name, description, price, quantityInStock, version, null);
    }

    public Product(String id, String name, String description, Money price, int quantityInStock, long version,
            String category) {
        this(id, name, description, price, quantityInStock, 0, version, category);
    }

    public Product(String id, String name, String description, Money price, int quantityInStock, int quantityReserved,
            long version, String category) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Product id is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Product name is required");
        }
        if (price == null) {
            throw new IllegalArgumentException("Price is required");
        }
        if (quantityInStock < 0) {
            throw new IllegalArgumentException("Quantity in stock cannot be negative");
        }
        if (quantityReserved < 0) {
            throw new IllegalArgumentException("Quantity reserved cannot be negative");
        }
        this.id = id;
        this.name = name;
        this.description = description;
        this.price = price;
        this.quantityInStock = quantityInStock;
        this.quantityReserved = quantityReserved;
        this.version = version;
        this.category = category;
    }

    /** Changes what an admin can edit. Units held by unpaid orders stay held, so stock cannot drop below them. */
    public Product withDetails(String name, String description, Money price, int quantityInStock, String category) {
        if (quantityInStock < quantityReserved && quantityInStock < this.quantityInStock) {
            throw new IllegalStateException("Stock cannot drop below the " + quantityReserved
                    + " units reserved for product: " + id);
        }
        return new Product(id, name, description, price, quantityInStock, quantityReserved, version, category);
    }

    /** Units a customer can still order. A database that was oversold before reservations existed gives 0. */
    public int available() {
        return Math.max(0, quantityInStock - quantityReserved);
    }

    /** Holds units for an order that is not paid yet. */
    public Product reserve(long quantity) {
        requirePositive(quantity);
        if (quantity > available()) {
            throw new IllegalStateException("Insufficient inventory for product: " + id);
        }
        return withStock(quantityInStock, quantityReserved + (int) quantity);
    }

    /** Gives back units held by an order that was cancelled or timed out. */
    public Product release(long quantity) {
        requireReserved(quantity);
        return withStock(quantityInStock, quantityReserved - (int) quantity);
    }

    /** Turns held units into sold units when their order is paid. */
    public Product deductReserved(long quantity) {
        requireReserved(quantity);
        if (quantity > quantityInStock) {
            throw new IllegalStateException("Insufficient inventory for product: " + id);
        }
        return withStock(quantityInStock - (int) quantity, quantityReserved - (int) quantity);
    }

    private void requireReserved(long quantity) {
        requirePositive(quantity);
        if (quantity > quantityReserved) {
            throw new IllegalStateException("Only " + quantityReserved + " units are reserved for product: " + id);
        }
    }

    private static void requirePositive(long quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
    }

    private Product withStock(int inStock, int reserved) {
        return new Product(id, name, description, price, inStock, reserved, version, category);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public Money getPrice() {
        return price;
    }

    public int getQuantityInStock() {
        return quantityInStock;
    }

    public int getQuantityReserved() {
        return quantityReserved;
    }

    public long getVersion() {
        return version;
    }

    public String getCategory() {
        return category;
    }
}
