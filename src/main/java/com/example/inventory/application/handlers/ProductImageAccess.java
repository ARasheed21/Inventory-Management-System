package com.example.inventory.application.handlers;

import org.springframework.stereotype.Component;

import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.domain.entities.ProductImages;
import com.example.inventory.domain.repositories.ProductImageRepository;
import com.example.inventory.domain.repositories.ProductRepository;

/** Finds the photos of a product that is about to change. */
@Component
class ProductImageAccess {

    private final ProductRepository products;
    private final ProductImageRepository images;

    ProductImageAccess(ProductRepository products, ProductImageRepository images) {
        this.products = products;
        this.images = images;
    }

    /** Others who change the photos of this product wait until the current transaction ends. */
    ProductImages lock(String productId) {
        products.findByIdForUpdate(productId).orElseThrow(
                () -> new ResourceNotFoundException("Product not found: " + productId));
        return images.findByProductId(productId);
    }
}
