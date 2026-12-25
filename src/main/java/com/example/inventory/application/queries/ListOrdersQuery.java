package com.example.inventory.application.queries;

/** Without a customer id it covers all customers, so callers must set it for anyone but admins. */
public record ListOrdersQuery(String customerId, String status, int page, int size) {
}
