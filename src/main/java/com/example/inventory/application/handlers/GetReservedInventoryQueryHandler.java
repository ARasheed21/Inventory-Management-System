package com.example.inventory.application.handlers;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.application.dto.ReservedInventoryItem;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.domain.entities.Product;

@Component
public class GetReservedInventoryQueryHandler {

    private final ProductRepository productRepository;

    public GetReservedInventoryQueryHandler(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public List<ReservedInventoryItem> handle() {
        return productRepository.findAll().stream()
                .map(this::toItem)
                .toList();
    }

    private ReservedInventoryItem toItem(Product product) {
        return new ReservedInventoryItem(
                product.getId(),
                product.getName(),
                product.getQuantityInStock(),
                product.getQuantityReserved(),
                product.available());
    }
}
