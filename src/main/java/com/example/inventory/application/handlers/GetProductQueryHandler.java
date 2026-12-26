package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.dto.ProductResponse;
import com.example.inventory.application.queries.GetProductQuery;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.application.ResourceNotFoundException;

@Component
public class GetProductQueryHandler {

    private final ProductRepository productRepository;
    private final ProductResponses productResponses;

    public GetProductQueryHandler(ProductRepository productRepository, ProductResponses productResponses) {
        this.productRepository = productRepository;
        this.productResponses = productResponses;
    }

    public ProductResponse handle(GetProductQuery query) {
        return productRepository.findById(query.productId())
                .map(productResponses::of)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + query.productId()));
    }
}
