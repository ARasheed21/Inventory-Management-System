package com.example.inventory.application.handlers;

import java.util.List;

import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.ReorderProductImagesCommand;
import com.example.inventory.application.dto.ProductImageResponse;
import com.example.inventory.domain.entities.ProductImages;
import com.example.inventory.domain.repositories.ProductImageRepository;

@Component
public class ReorderProductImagesCommandHandler {

    private final ProductImageAccess access;
    private final ProductImageRepository images;
    private final ProductResponses productResponses;
    private final RetryingTransaction transaction;

    public ReorderProductImagesCommandHandler(ProductImageAccess access, ProductImageRepository images,
            ProductResponses productResponses, RetryingTransaction transaction) {
        this.access = access;
        this.images = images;
        this.productResponses = productResponses;
        this.transaction = transaction;
    }

    public List<ProductImageResponse> handle(ReorderProductImagesCommand command) {
        return transaction.execute(() -> {
            ProductImages reordered = access.lock(command.productId()).reorder(command.imageIds());
            images.save(reordered);
            return productResponses.imagesOf(reordered);
        });
    }
}
