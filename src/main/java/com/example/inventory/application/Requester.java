package com.example.inventory.application;

import com.example.inventory.domain.entities.Order;

/**
 * The user a command or query runs for. Ownership is decided here, inside the application layer, so
 * that every entry point gets the same rule before anything is changed.
 *
 * @param username            login name, which is also the customer id on that user's orders
 * @param canAccessAllOrders  true for callers allowed to act on any customer's order
 */
public record Requester(String username, boolean canAccessAllOrders) {

    public boolean mayAccess(Order order) {
        return canAccessAllOrders || (username != null && username.equals(order.getCustomerId()));
    }
}
