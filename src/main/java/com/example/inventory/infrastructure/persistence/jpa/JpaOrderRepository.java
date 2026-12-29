package com.example.inventory.infrastructure.persistence.jpa;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.domain.entities.Order;
import com.example.inventory.domain.entities.Payment;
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
    public SearchResult search(String customerId, Set<OrderStatus> statuses, SortOrder sortOrder, int page,
            int size) {
        List<String> statusNames = statuses.stream().map(OrderStatus::name).toList();
        Specification<OrderJpaEntity> filter = (root, query, cb) -> {
            Predicate byStatus = root.get("status").in(statusNames);
            return customerId == null ? byStatus : cb.and(byStatus, cb.equal(root.get("customerId"), customerId));
        };
        Sort.Direction direction = sortOrder == SortOrder.NEWEST_FIRST ? Sort.Direction.DESC : Sort.Direction.ASC;

        int safeSize = Math.clamp(size, 1, 100);
        // The database counts the rows to skip in an int
        int safePage = Math.clamp(page, 0, Integer.MAX_VALUE / safeSize);
        Page<OrderJpaEntity> result = orderJpaEntityRepository.findAll(filter,
                PageRequest.of(safePage, safeSize, Sort.by(direction, "createdAt", "id")));

        // Loads the items of the whole page at once, instead of order by order
        findEntities(result.getContent().stream().map(OrderJpaEntity::getExternalId).toList());
        return new SearchResult(result.getContent().stream().map(orderJpaMapper::toDomain).toList(),
                result.getTotalElements(), safePage, safeSize);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findExpiredPendingOrderIds(Instant now) {
        return entityManager.createQuery(
                "SELECT o.externalId FROM OrderJpaEntity o "
                        + "WHERE o.status = :pendingStatus AND o.reservedUntil < :now "
                        + "AND (o.reservedUntil < :endOfExtraTime OR NOT EXISTS (SELECT p.id FROM PaymentJpaEntity p "
                        + "WHERE p.orderId = o.externalId AND p.status = :started)) ORDER BY o.reservedUntil",
                String.class)
                .setParameter("pendingStatus", OrderStatus.PENDING.name())
                .setParameter("now", now)
                .setParameter("endOfExtraTime", now.minus(Payment.EXTRA_TIME))
                .setParameter("started", Payment.Status.STARTED)
                .getResultList();
    }

    @Override
    @Transactional
    public void delete(String id) {
        orderJpaEntityRepository.findByExternalId(id).ifPresent(orderJpaEntityRepository::delete);
    }
}
