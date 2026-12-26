package com.example.inventory.application.dto;

import java.util.List;

import com.example.inventory.domain.entities.Product;

public record ProductResponse(String id, String name, String description, String price, String currency,
        int quantityInStock, int quantityAvailable, String category, long version, List<ProductImageResponse> images) {

    public static ProductResponse from(Product product, List<ProductImageResponse> images) {
        return new ProductResponse(product.getId(), product.getName(), product.getDescription(),
                product.getPrice().amount().toPlainString(), product.getPrice().currency(),
                product.getQuantityInStock(), product.available(), product.getCategory(), product.getVersion(), images);
    }
}
