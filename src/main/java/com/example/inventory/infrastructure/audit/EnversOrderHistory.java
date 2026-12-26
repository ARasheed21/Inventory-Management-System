package com.example.inventory.infrastructure.audit;

import java.time.Instant;
import java.util.List;

import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.query.AuditEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.inventory.application.dto.OrderTimelineEntry;
import com.example.inventory.application.ports.OrderHistory;
import com.example.inventory.domain.valueobjects.OrderStatus;
import com.example.inventory.infrastructure.persistence.jpa.OrderJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.OrderJpaEntityRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** Reads the status changes from the audit history. */
@Component
public class EnversOrderHistory implements OrderHistory {

    private final OrderJpaEntityRepository orders;

    @PersistenceContext
    private EntityManager entityManager;

    public EnversOrderHistory(OrderJpaEntityRepository orders) {
        this.orders = orders;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderTimelineEntry> statusesOf(String orderId) {
        return orders.findByExternalId(orderId).map(order -> read(order.getId())).orElse(List.of());
    }

    @SuppressWarnings("unchecked")
    private List<OrderTimelineEntry> read(Long internalId) {
        List<Object[]> rows = AuditReaderFactory.get(entityManager).createQuery()
                .forRevisionsOfEntity(OrderJpaEntity.class, false, false)
                .add(AuditEntity.id().eq(internalId))
                .addProjection(AuditEntity.property("status"))
                .addProjection(AuditEntity.revisionProperty("timestamp"))
                .addOrder(AuditEntity.revisionNumber().asc())
                .getResultList();
        return rows.stream()
                .map(row -> new OrderTimelineEntry(OrderStatus.valueOf((String) row[0]),
                        Instant.ofEpochMilli((Long) row[1])))
                .toList();
    }
}
