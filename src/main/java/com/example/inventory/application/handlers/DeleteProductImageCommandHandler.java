package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.DeleteProductImageCommand;
import com.example.inventory.application.ports.ProductImageFiles;
import com.example.inventory.domain.entities.ProductImages;
import com.example.inventory.domain.repositories.ProductImageRepository;

@Component
public class DeleteProductImageCommandHandler {

    private final ProductImageAccess access;
    private final ProductImageRepository images;
    private final ProductImageFiles files;
    private final RetryingTransaction transaction;

    public DeleteProductImageCommandHandler(ProductImageAccess access, ProductImageRepository images,
            ProductImageFiles files, RetryingTransaction transaction) {
        this.access = access;
        this.images = images;
        this.files = files;
        this.transaction = transaction;
    }

    public void handle(DeleteProductImageCommand command) {
        transaction.execute(() -> {
            ProductImages current = access.lock(command.productId());
            if (!current.contains(command.imageId())) {
                throw new ResourceNotFoundException("Photo not found: " + command.imageId());
            }
            files.delete(command.imageId());
            images.save(current.remove(command.imageId()));
            return null;
        });
    }
}
