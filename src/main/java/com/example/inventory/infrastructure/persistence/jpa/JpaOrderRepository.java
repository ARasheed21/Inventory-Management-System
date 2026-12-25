package com.example.inventory.infrastructure.persistence.jpa;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.repositories.OrderRepository;
import com.example.inventory.domain.valueobjects.OrderStatus;

@Repository
public class JpaOrderRepository implements OrderRepository {
    private final OrderJpaEntityRepository orderJpaEntityRepository;
    private final OrderJpaMapper orderJpaMapper;

    @PersistenceContext
    private EntityManager entityManager;

    public JpaOrderRepository(OrderJpaEntityRepository orderJpaEntityRepository) {
        this.orderJpaEntityRepository = orderJpaEntityRepository;
        this.orderJpaMapper = new OrderJpaMapper();
    }

    @Override
    @Transactional
    public Order save(Order order) {
        OrderJpaEntity entity = orderJpaEntityRepository.findByExternalId(order.getId()).orElse(null);
        if (entity == null) {
            return orderJpaMapper.toDomain(
                    orderJpaEntityRepository.saveAndFlush(orderJpaMapper.toEntity(order)));
        }
        copyChanges(order, entity);
        return orderJpaMapper.toDomain(orderJpaEntityRepository.saveAndFlush(entity));
    }

    @Override
    @Transactional
    public void saveAll(List<Order> orders) {
        Map<String, OrderJpaEntity> entities = findEntities(orders.stream().map(Order::getId).toList()).stream()
                .collect(Collectors.toMap(OrderJpaEntity::getExternalId, Function.identity()));
        orders.forEach(order -> copyChanges(order, entities.get(order.getId())));
        entityManager.flush();
    }

    private static void copyChanges(Order order, OrderJpaEntity entity) {
        if (entity == null || entity.getVersion() != order.getVersion()) {
            throw new ObjectOptimisticLockingFailureException(OrderJpaEntity.class, order.getId());
        }

        // Everything else about an order is fixed when it is placed
        entity.setStatus(order.getStatus().name());
        entity.setUpdatedAt(order.getUpdatedAt());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Order> findById(String id) {
        return orderJpaEntityRepository.findByExternalId(id).map(orderJpaMapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findByIds(List<String> ids) {
        return findEntities(ids).stream().map(orderJpaMapper::toDomain).toList();
    }

    private List<OrderJpaEntity> findEntities(List<String> ids) {
        return entityManager.createQuery(
                "SELECT DISTINCT o FROM OrderJpaEntity o LEFT JOIN FETCH o.items WHERE o.externalId IN :ids",
                OrderJpaEntity.class)
                .setParameter("ids", ids)
                .getResultList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findByCustomerId(String customerId) {
        return orderJpaEntityRepository.findAll().stream()
                .filter(entity -> customerId.equals(entity.getCustomerId()))
                .map(orderJpaMapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findAll() {
        return orderJpaEntityRepository.findAll().stream().map(orderJpaMapper::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findExpiredPendingOrderIds(Instant now) {
        return entityManager.createQuery(
                "SELECT o.externalId FROM OrderJpaEntity o "
                        + "WHERE o.status = :pendingStatus AND o.reservedUntil < :now ORDER BY o.reservedUntil",
                String.class)
                .setParameter("pendingStatus", OrderStatus.PENDING.name())
                .setParameter("now", now)
                .getResultList();
    }

    @Override
    @Transactional
    public void delete(String id) {
        orderJpaEntityRepository.findByExternalId(id).ifPresent(orderJpaEntityRepository::delete);
    }
}
