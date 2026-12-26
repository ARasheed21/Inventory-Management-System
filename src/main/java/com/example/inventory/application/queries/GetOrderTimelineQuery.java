package com.example.inventory.application.queries;

import com.example.inventory.application.Requester;

public record GetOrderTimelineQuery(String orderId, Requester requester) {
}
