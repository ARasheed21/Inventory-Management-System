package com.example.inventory.infrastructure.persistence.jpa;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.domain.entities.ProductImages;
import com.example.inventory.domain.repositories.ProductImageRepository;

@Repository
public class JpaProductImageRepository implements ProductImageRepository {

    private final ProductImageJpaEntityRepository entities;

    public JpaProductImageRepository(ProductImageJpaEntityRepository entities) {
        this.entities = entities;
    }

    @Override
    @Transactional(readOnly = true)
    public ProductImages findByProductId(String productId) {
        return findByProductIds(List.of(productId)).getOrDefault(productId, new ProductImages(productId, List.of()));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, ProductImages> findByProductIds(Collection<String> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<String, List<String>> idsByProduct = entities.findByProductIdInOrderByPosition(productIds).stream()
                .collect(groupingBy(ProductImageJpaEntity::getProductId,
                        mapping(ProductImageJpaEntity::getId, toList())));
        return idsByProduct.entrySet().stream()
                .collect(toMap(Map.Entry::getKey, entry -> new ProductImages(entry.getKey(), entry.getValue())));
    }

    @Override
    @Transactional
    public void save(ProductImages images) {
        Map<String, ProductImageJpaEntity> stored = entities
                .findByProductIdInOrderByPosition(List.of(images.getProductId())).stream()
                .collect(toMap(ProductImageJpaEntity::getId, Function.identity()));

        List<ProductImageJpaEntity> added = new ArrayList<>();
        for (int position = 0; position < images.getImageIds().size(); position++) {
            String id = images.getImageIds().get(position);
            ProductImageJpaEntity known = stored.remove(id);
            if (known != null) {
                known.setPosition(position);
            } else {
                added.add(new ProductImageJpaEntity(id, images.getProductId(), position, Instant.now()));
            }
        }
        entities.deleteAll(stored.values());
        // Written at once, because the files refer to these rows
        entities.saveAllAndFlush(added);
    }
}
