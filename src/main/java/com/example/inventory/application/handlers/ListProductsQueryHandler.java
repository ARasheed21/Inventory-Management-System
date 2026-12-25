package com.example.inventory.application.handlers;

import java.util.List;

import org.springframework.stereotype.Component;

import com.example.inventory.application.dto.ProductPage;
import com.example.inventory.application.dto.ProductResponse;
import com.example.inventory.application.queries.ListProductsQuery;
import com.example.inventory.domain.repositories.ProductRepository;

@Component
public class ListProductsQueryHandler {
    private final ProductRepository productRepository;

    public ListProductsQueryHandler(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public ProductPage handle(ListProductsQuery query) {
        ProductRepository.SearchResult result = productRepository.search(query.searchTerm(), query.category(),
                query.page(), query.size());
        List<ProductResponse> content = result.products().stream()
                .map(ProductResponse::from)
                .toList();
        return new ProductPage(content, result.total(), result.page(), result.size());
    }
}
