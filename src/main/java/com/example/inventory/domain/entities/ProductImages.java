package com.example.inventory.domain.entities;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** The photos of one product in display order. The first one is the cover. Immutable. */
public final class ProductImages {

    public static final int MAX_IMAGES = 5;

    private final String productId;
    private final List<String> imageIds;

    public ProductImages(String productId, List<String> imageIds) {
        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("Product id is required");
        }
        this.productId = productId;
        this.imageIds = List.copyOf(imageIds);
    }

    public void requireRoom() {
        if (imageIds.size() >= MAX_IMAGES) {
            throw new IllegalStateException("A product can have at most " + MAX_IMAGES + " photos");
        }
    }

    public ProductImages add(String imageId) {
        requireRoom();
        List<String> more = new ArrayList<>(imageIds);
        more.add(imageId);
        return new ProductImages(productId, more);
    }

    public ProductImages reorder(List<String> newOrder) {
        if (newOrder.size() != imageIds.size() || !new HashSet<>(newOrder).equals(new HashSet<>(imageIds))) {
            throw new IllegalStateException(
                    "The new order must name each current photo of the product once. Reload the product and try again");
        }
        return new ProductImages(productId, newOrder);
    }

    public ProductImages remove(String imageId) {
        return new ProductImages(productId, imageIds.stream().filter(id -> !id.equals(imageId)).toList());
    }

    public boolean contains(String imageId) {
        return imageIds.contains(imageId);
    }

    public String getProductId() {
        return productId;
    }

    public List<String> getImageIds() {
        return imageIds;
    }
}
