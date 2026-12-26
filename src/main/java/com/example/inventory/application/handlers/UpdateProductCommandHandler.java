package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.UpdateProductCommand;
import com.example.inventory.application.dto.ProductResponse;
import com.example.inventory.application.dto.UpdateProductRequest;
import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.repositories.ProductRepository;
import com.example.inventory.domain.valueobjects.Money;

@Component
public class UpdateProductCommandHandler {
    private final ProductRepository productRepository;
    private final RetryingTransaction transaction;
    private final ProductResponses productResponses;

    public UpdateProductCommandHandler(ProductRepository productRepository, RetryingTransaction transaction,
            ProductResponses productResponses) {
        this.productRepository = productRepository;
        this.transaction = transaction;
        this.productResponses = productResponses;
    }

    public ProductResponse handle(UpdateProductCommand command) {
        UpdateProductRequest request = command.request();
        validateRequest(request);
        return transaction.execute(() -> update(command.productId(), request));
    }

    private ProductResponse update(String productId, UpdateProductRequest request) {
        Product existing = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + productId));
        if (request.version() != null && request.version() != existing.getVersion()) {
            throw new IllegalStateException("Product was changed since it was loaded. Reload it and try again: "
                    + productId);
        }

        Product updated = existing.withDetails(request.name(), request.description(),
                Money.of(request.price(), request.currency()), request.quantityInStock(),
                request.category() != null ? request.category() : existing.getCategory());
        Product saved = productRepository.save(updated);
        return productResponses.of(saved);
    }

    private void validateRequest(UpdateProductRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new IllegalArgumentException("Product name is required");
        }
        if (request.price() == null || request.price().isBlank()) {
            throw new IllegalArgumentException("Price is required");
        }
        if (request.currency() == null || request.currency().isBlank()) {
            throw new IllegalArgumentException("Currency is required");
        }
    }
}
