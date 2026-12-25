package com.example.inventory.application.dto;

import java.util.List;

import com.example.inventory.domain.repositories.OrderRepository;

public record OrderPage(List<OrderResponse> content, long total, int page, int size) {

    public static OrderPage of(OrderRepository.SearchResult result) {
        return new OrderPage(result.orders().stream().map(OrderResponse::of).toList(), result.total(),
                result.page(), result.size());
    }
}
