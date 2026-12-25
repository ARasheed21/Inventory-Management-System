package com.example.inventory.infrastructure.persistence.jpa;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AccountJpaEntityRepository extends JpaRepository<AccountJpaEntity, Long> {

    Optional<AccountJpaEntity> findByUsername(String username);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    /** Roles are stored as a comma-separated list. */
    @Query("SELECT COUNT(a) > 0 FROM AccountJpaEntity a WHERE CONCAT(',', a.roles, ',') LIKE '%,ADMIN,%'")
    boolean existsAdmin();
}
