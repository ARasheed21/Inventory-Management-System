package com.example.inventory.application.handlers;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.example.inventory.application.dto.ProductImageResponse;
import com.example.inventory.application.dto.ProductResponse;
import com.example.inventory.application.ports.ImageSize;
import com.example.inventory.application.ports.ProductImageFiles;
import com.example.inventory.domain.entities.Product;
import com.example.inventory.domain.entities.ProductImages;
import com.example.inventory.domain.repositories.ProductImageRepository;

/** Completes products with their photos. One query, however many products there are. */
@Component
public class ProductResponses {

    private final ProductImageRepository productImages;
    private final ProductImageFiles files;

    public ProductResponses(ProductImageRepository productImages, ProductImageFiles files) {
        this.productImages = productImages;
        this.files = files;
    }

    public ProductResponse of(Product product) {
        return of(List.of(product)).get(0);
    }

    public List<ProductResponse> of(List<Product> products) {
        Map<String, ProductImages> images = productImages
                .findByProductIds(products.stream().map(Product::getId).toList());
        return products.stream()
                .map(product -> ProductResponse.from(product, images.containsKey(product.getId())
                        ? imagesOf(images.get(product.getId()))
                        : List.of()))
                .toList();
    }

    List<ProductImageResponse> imagesOf(ProductImages images) {
        return images.getImageIds().stream().map(this::image).toList();
    }

    ProductImageResponse image(String imageId) {
        return new ProductImageResponse(imageId, files.addressOf(imageId, ImageSize.SMALL),
                files.addressOf(imageId, ImageSize.LARGE));
    }
}
