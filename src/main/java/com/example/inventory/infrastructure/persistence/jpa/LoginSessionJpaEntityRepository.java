package com.example.inventory.infrastructure.persistence.jpa;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface LoginSessionJpaEntityRepository extends JpaRepository<LoginSessionJpaEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM LoginSessionJpaEntity s WHERE s.id = :id")
    Optional<LoginSessionJpaEntity> findByIdForUpdate(String id);

    /** Does nothing if the session is already gone. */
    @Modifying
    @Query("DELETE FROM LoginSessionJpaEntity s WHERE s.id = :id")
    void end(String id);

    @Modifying
    @Query("DELETE FROM LoginSessionJpaEntity s WHERE s.accountId = :accountId AND s.expiresAt < :now")
    void deleteExpired(String accountId, Instant now);
}
