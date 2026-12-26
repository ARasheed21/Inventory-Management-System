package com.example.inventory.infrastructure.persistence.jpa;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductImageJpaEntityRepository extends JpaRepository<ProductImageJpaEntity, String> {

    List<ProductImageJpaEntity> findByProductIdInOrderByPosition(Collection<String> productIds);
}
