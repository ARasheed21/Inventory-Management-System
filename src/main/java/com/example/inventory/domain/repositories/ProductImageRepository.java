package com.example.inventory.domain.repositories;

import java.util.Collection;
import java.util.Map;

import com.example.inventory.domain.entities.ProductImages;

/** Which photos a product has and in which order. The files themselves are kept elsewhere. */
public interface ProductImageRepository {

    /** Empty when the product has no photos or does not exist. */
    ProductImages findByProductId(String productId);

    /** The photos of several products in one query, by product id. Products without photos are left out. */
    Map<String, ProductImages> findByProductIds(Collection<String> productIds);

    /** Lock the product first, so that two changes at once do not overwrite each other. */
    void save(ProductImages images);
}
