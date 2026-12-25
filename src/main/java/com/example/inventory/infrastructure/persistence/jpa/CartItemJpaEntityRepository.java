package com.example.inventory.infrastructure.persistence.jpa;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemJpaEntityRepository extends JpaRepository<CartItemJpaEntity, Long> {
    Optional<CartItemJpaEntity> findByExternalId(String externalId);

    List<CartItemJpaEntity> findByCustomerId(String customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select item from CartItemJpaEntity item where item.customerId = :customerId order by item.id")
    List<CartItemJpaEntity> findByCustomerIdForUpdate(@Param("customerId") String customerId);

    Optional<CartItemJpaEntity> findByCustomerIdAndProductId(String customerId, String productId);
}
