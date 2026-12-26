package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.dto.ProductPage;
import com.example.inventory.application.queries.ListProductsQuery;
import com.example.inventory.domain.repositories.ProductRepository;

@Component
public class ListProductsQueryHandler {
    private final ProductRepository productRepository;
    private final ProductResponses productResponses;

    public ListProductsQueryHandler(ProductRepository productRepository, ProductResponses productResponses) {
        this.productRepository = productRepository;
        this.productResponses = productResponses;
    }

    public ProductPage handle(ListProductsQuery query) {
        ProductRepository.SearchResult result = productRepository.search(query.searchTerm(), query.category(),
                query.page(), query.size());
        return new ProductPage(productResponses.of(result.products()), result.total(), result.page(), result.size());
    }
}
