package com.example.inventory.infrastructure.persistence.jpa;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "product_images")
public class ProductImageJpaEntity {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ProductImageJpaEntity() {
    }

    public ProductImageJpaEntity(String id, String productId, int position, Instant createdAt) {
        this.id = id;
        this.productId = productId;
        this.position = position;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getProductId() {
        return productId;
    }

    public void setPosition(int position) {
        this.position = position;
    }
}
