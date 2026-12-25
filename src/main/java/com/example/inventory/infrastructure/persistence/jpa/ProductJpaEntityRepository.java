package com.example.inventory.infrastructure.persistence.jpa;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ProductJpaEntityRepository
        extends JpaRepository<ProductJpaEntity, Long>, JpaSpecificationExecutor<ProductJpaEntity> {
    Optional<ProductJpaEntity> findByExternalId(String externalId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ProductJpaEntity p WHERE p.externalId = :externalId")
    Optional<ProductJpaEntity> findByExternalIdForUpdate(@Param("externalId") String externalId);

    @Query("SELECT MIN(p.category) FROM ProductJpaEntity p WHERE TRIM(p.category) <> '' "
            + "GROUP BY LOWER(p.category) ORDER BY LOWER(p.category)")
    List<String> findCategories();
}
