package com.example.inventory.domain.repositories;

import java.util.List;
import java.util.Optional;

import com.example.inventory.domain.entities.Product;

public interface ProductRepository {
    Optional<Product> findById(String id);

    /**
     * Reads a product that is about to change. Others who want to change it wait until this transaction ends,
     * so buyers of a popular product queue instead of colliding. Lock several products in id order.
     */
    Optional<Product> findByIdForUpdate(String id);

    List<Product> findAll();

    SearchResult search(String searchTerm, String category, int page, int size);

    /** The categories in use, alphabetically. Spellings that differ only in case count as one. */
    List<String> findCategories();

    Product save(Product product);

    record SearchResult(List<Product> products, long total, int page, int size) {
    }
}
