package com.example.inventory.application.ports;

import java.util.List;

import com.example.inventory.application.dto.OrderTimelineEntry;

public interface OrderHistory {

    /**
     * The status of the order after each saved change, oldest first. A status can repeat. Empty when nothing was
     * recorded.
     */
    List<OrderTimelineEntry> statusesOf(String orderId);
}
