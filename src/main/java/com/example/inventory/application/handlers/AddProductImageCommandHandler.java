package com.example.inventory.application.handlers;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.example.inventory.application.RetryingTransaction;
import com.example.inventory.application.commands.AddProductImageCommand;
import com.example.inventory.application.dto.ProductImageResponse;
import com.example.inventory.application.ports.PhotoProcessor;
import com.example.inventory.application.ports.PhotoProcessor.Photo;
import com.example.inventory.application.ports.ProductImageFiles;
import com.example.inventory.domain.repositories.ProductImageRepository;

@Component
public class AddProductImageCommandHandler {

    private final ProductImageAccess access;
    private final ProductImageRepository images;
    private final ProductImageFiles files;
    private final PhotoProcessor photoProcessor;
    private final ProductResponses productResponses;
    private final RetryingTransaction transaction;

    public AddProductImageCommandHandler(ProductImageAccess access, ProductImageRepository images,
            ProductImageFiles files, PhotoProcessor photoProcessor, ProductResponses productResponses,
            RetryingTransaction transaction) {
        this.access = access;
        this.images = images;
        this.files = files;
        this.photoProcessor = photoProcessor;
        this.productResponses = productResponses;
        this.transaction = transaction;
    }

    /**
     * The slow work comes before the lock, because orders for the product wait for the same lock. It also comes before
     * any database query: a request keeps its connection from the first one on, and waiting uploads would take them all.
     */
    public ProductImageResponse handle(AddProductImageCommand command) {
        Photo photo = photoProcessor.process(command.upload());
        String imageId = UUID.randomUUID().toString();
        return transaction.execute(() -> {
            images.save(access.lock(command.productId()).add(imageId));
            files.store(imageId, photo);
            return productResponses.image(imageId);
        });
    }
}
