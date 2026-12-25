package com.example.inventory.application.queries;

import com.example.inventory.application.Requester;

public record GetOrderQuery(String orderId, Requester requester) {
}
