package com.example.inventory.infrastructure.persistence.jpa;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.domain.entities.Payment;
import com.example.inventory.domain.repositories.PaymentRepository;
import com.example.inventory.domain.valueobjects.PaymentTransaction;

@Repository
public class JpaPaymentRepository implements PaymentRepository {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional
    public void save(Payment payment) {
        entityManager.merge(new PaymentJpaEntity(payment));
        entityManager.flush();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Payment> findById(String id) {
        return Optional.ofNullable(entityManager.find(PaymentJpaEntity.class, id)).map(PaymentJpaEntity::toDomain);
    }

    @Override
    @Transactional
    public Optional<Payment> findByIdForUpdate(String id) {
        return findForUpdate("id", id);
    }

    @Override
    @Transactional
    public Optional<Payment> findByGatewayOrderIdForUpdate(String gatewayOrderId) {
        return findForUpdate("gatewayOrderId", gatewayOrderId);
    }

    private Optional<Payment> findForUpdate(String field, String value) {
        return entityManager
                .createQuery("SELECT p FROM PaymentJpaEntity p WHERE p." + field + " = :value", PaymentJpaEntity.class)
                .setParameter("value", value)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream().findFirst().map(PaymentJpaEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findIdsToCheck(Instant now, int limit) {
        return entityManager.createQuery(
                "SELECT p.id FROM PaymentJpaEntity p WHERE p.status = :started AND p.nextCheckAt <= :now"
                        + " ORDER BY p.nextCheckAt",
                String.class)
                .setParameter("started", Payment.Status.STARTED)
                .setParameter("now", now)
                .setMaxResults(limit)
                .getResultList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findOpenIds(String orderId) {
        return entityManager.createQuery(
                "SELECT p.id FROM PaymentJpaEntity p WHERE p.orderId = :orderId AND p.status = :started"
                        + " ORDER BY p.createdAt",
                String.class)
                .setParameter("orderId", orderId)
                .setParameter("started", Payment.Status.STARTED)
                .getResultList();
    }

    @Override
    @Transactional
    public void saveTransaction(PaymentTransaction transaction) {
        entityManager.merge(new PaymentTransactionJpaEntity(transaction));
        entityManager.flush();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PaymentTransaction> findTransaction(String id) {
        return Optional.ofNullable(entityManager.find(PaymentTransactionJpaEntity.class, id))
                .map(PaymentTransactionJpaEntity::toDomain);
    }

    @Override
    @Transactional
    public Optional<PaymentTransaction> findTransactionForUpdate(String id) {
        return entityManager
                .createQuery("SELECT t FROM PaymentTransactionJpaEntity t WHERE t.id = :id",
                        PaymentTransactionJpaEntity.class)
                .setParameter("id", id)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream().findFirst().map(PaymentTransactionJpaEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findTransactionIdsToRefund(Instant now, int limit) {
        return entityManager.createQuery(
                "SELECT t.id FROM PaymentTransactionJpaEntity t WHERE t.nextRefundCheckAt <= :now"
                        + " ORDER BY t.nextRefundCheckAt",
                String.class)
                .setParameter("now", now)
                .setMaxResults(limit)
                .getResultList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Payment> findByOrderId(String orderId) {
        return entityManager.createQuery(
                "SELECT p FROM PaymentJpaEntity p WHERE p.orderId = :orderId ORDER BY p.createdAt, p.id",
                PaymentJpaEntity.class)
                .setParameter("orderId", orderId)
                .getResultStream().map(PaymentJpaEntity::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentTransaction> findTransactionsOfOrder(String orderId) {
        return entityManager.createQuery(
                "SELECT t FROM PaymentTransactionJpaEntity t WHERE t.paymentId IN"
                        + " (SELECT p.id FROM PaymentJpaEntity p WHERE p.orderId = :orderId)"
                        + " ORDER BY t.createdAt, t.id",
                PaymentTransactionJpaEntity.class)
                .setParameter("orderId", orderId)
                .getResultStream().map(PaymentTransactionJpaEntity::toDomain).toList();
    }
}
