package com.example.inventory.application.handlers;

import java.util.List;

import org.springframework.stereotype.Component;

import com.example.inventory.domain.repositories.ProductRepository;

@Component
public class ListCategoriesQueryHandler {
    private final ProductRepository productRepository;

    public ListCategoriesQueryHandler(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public List<String> handle() {
        return productRepository.findCategories();
    }
}
