package com.example.inventory.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditEntity;
import org.hibernate.envers.query.AuditQuery;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.inventory.application.ResourceNotFoundException;
import com.example.inventory.infrastructure.persistence.jpa.AuditRevisionEntity;
import com.example.inventory.infrastructure.persistence.jpa.OrderJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.OrderJpaEntityRepository;
import com.example.inventory.infrastructure.persistence.jpa.ProductJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.ProductJpaEntityRepository;
import com.example.inventory.web.dto.ApiError;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@RestController
@RequestMapping("/admin/audit")
@Tag(name = "Audit", description = "Admin audit-history endpoints")
public class AuditHistoryController {

    @PersistenceContext
    private EntityManager entityManager;

    private final ProductJpaEntityRepository productJpaEntityRepository;
    private final OrderJpaEntityRepository orderJpaEntityRepository;

    public AuditHistoryController(ProductJpaEntityRepository productJpaEntityRepository,
            OrderJpaEntityRepository orderJpaEntityRepository) {
        this.productJpaEntityRepository = productJpaEntityRepository;
        this.orderJpaEntityRepository = orderJpaEntityRepository;
    }

    public record AuditEntryResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Number of the change, higher is later") long revision,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "When it changed, in milliseconds since 1970") long timestamp,
            @Schema(description = "Username of whoever changed it, or system") String author,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Kind of change: ADD, MOD or DEL", example = "MOD") String revisionType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The fields as they were after the change") Map<String, Object> snapshot,
            @Schema(description = "The fields as they were before the change. Null for the first entry") Map<String, Object> previous) {
    }

    @Schema(description = "One page of the changes of a product")
    public record AuditHistoryPage(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Changes on this page, newest first") List<AuditEntryResponse> content,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Total number of changes", example = "42") long total,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Current page number (0-based)", example = "0") int page,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Page size", example = "20") int size) {
    }

    /** One change, as Envers tells it. */
    private record Revision(Object entity, AuditRevisionEntity info, RevisionType type) {
    }

    @GetMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    @Operation(summary = "Product change history", description = "One page of the changes of a product, newest first. Every order that reserves, buys or releases units adds one.")
    @ApiResponse(responseCode = "200", description = "Audit history returned")
    @ApiResponse(responseCode = "404", description = "No such product",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<AuditHistoryPage> productHistory(@PathVariable String id,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size (1-100)") @RequestParam(defaultValue = "20") int size) {
        ProductJpaEntity product = productJpaEntityRepository.findByExternalId(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + id));
        int safeSize = Math.clamp(size, 1, 100);
        // The database counts the rows to skip in an int
        int safePage = Math.clamp(page, 0, Integer.MAX_VALUE / safeSize);

        // One more than the page has, because it holds the values before the last change of the page
        List<Revision> newestFirst = revisions(revisionsOf(ProductJpaEntity.class, product.getId())
                .addOrder(AuditEntity.revisionNumber().desc())
                .setFirstResult(safePage * safeSize)
                .setMaxResults(safeSize + 1));
        List<AuditEntryResponse> content = new ArrayList<>();
        for (int i = 0; i < Math.min(safeSize, newestFirst.size()); i++) {
            content.add(entry(newestFirst.get(i), i + 1 < newestFirst.size() ? newestFirst.get(i + 1) : null));
        }
        long total = (Long) revisionsOf(ProductJpaEntity.class, product.getId())
                .addProjection(AuditEntity.revisionNumber().count())
                .getSingleResult();
        return ResponseEntity.ok(new AuditHistoryPage(content, total, safePage, safeSize));
    }

    @GetMapping("/orders/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    @Operation(summary = "Order change history", description = "Every change of an order, oldest first.")
    @ApiResponse(responseCode = "200", description = "Audit history returned")
    @ApiResponse(responseCode = "404", description = "No such order",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    public ResponseEntity<List<AuditEntryResponse>> orderHistory(@PathVariable String id) {
        OrderJpaEntity order = orderJpaEntityRepository.findByExternalId(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + id));
        List<Revision> oldestFirst = revisions(revisionsOf(OrderJpaEntity.class, order.getId())
                .addOrder(AuditEntity.revisionNumber().asc()));
        List<AuditEntryResponse> history = new ArrayList<>();
        for (int i = 0; i < oldestFirst.size(); i++) {
            history.add(entry(oldestFirst.get(i), i > 0 ? oldestFirst.get(i - 1) : null));
        }
        return ResponseEntity.ok(history);
    }

    private AuditQuery revisionsOf(Class<?> entityType, Long internalId) {
        return AuditReaderFactory.get(entityManager).createQuery()
                .forRevisionsOfEntity(entityType, false, true)
                .add(AuditEntity.id().eq(internalId));
    }

    @SuppressWarnings("unchecked")
    private static List<Revision> revisions(AuditQuery query) {
        return ((List<Object[]>) query.getResultList()).stream()
                .map(row -> new Revision(row[0], (AuditRevisionEntity) row[1], (RevisionType) row[2]))
                .toList();
    }

    private AuditEntryResponse entry(Revision revision, Revision before) {
        return new AuditEntryResponse(
                revision.info().getId(),
                revision.info().getTimestamp(),
                revision.info().getUserName(),
                revision.type().name(),
                snapshot(revision.entity()),
                before == null ? null : snapshot(before.entity()));
    }

    private Map<String, Object> snapshot(Object entity) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        if (entity instanceof ProductJpaEntity product) {
            snapshot.put("id", product.getExternalId());
            snapshot.put("name", product.getName());
            snapshot.put("description", product.getDescription());
            snapshot.put("price", product.getPrice());
            snapshot.put("currency", product.getCurrency());
            snapshot.put("quantityInStock", product.getQuantityInStock());
            snapshot.put("quantityReserved", product.getQuantityReserved());
            snapshot.put("category", product.getCategory());
        } else if (entity instanceof OrderJpaEntity order) {
            snapshot.put("id", order.getExternalId());
            snapshot.put("customerId", order.getCustomerId());
            snapshot.put("status", order.getStatus());
            snapshot.put("totalAmount", order.getTotalAmount());
            snapshot.put("currency", order.getCurrency());
        }
        return snapshot;
    }
}
