package com.example.inventory.application.queries;

public record GetFulfillmentQueueQuery(String status, int page, int size) {
}
