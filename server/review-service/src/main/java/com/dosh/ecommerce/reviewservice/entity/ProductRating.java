package com.dosh.ecommerce.reviewservice.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The visible rating of a product, kept here and copied to the catalog (which shows stars on product cards and
 * sorts by rating). sentToCatalog is false until the catalog has the latest numbers.
 */
@Entity
@Table(name = "product_rating", indexes = @Index(name = "idx_rating_unsent", columnList = "sentToCatalog"))
public class ProductRating {

    @Id
    private Long productId;

    @Column(precision = 3, scale = 2)
    private BigDecimal average;

    @Column(nullable = false)
    private int reviewCount;

    @Column(nullable = false)
    private boolean sentToCatalog;

    @Column(nullable = false)
    private Instant updatedAt;

    protected ProductRating() {
    }

    public ProductRating(Long productId) {
        this.productId = productId;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public Long getProductId() { return productId; }
    public BigDecimal getAverage() { return average; }
    public int getReviewCount() { return reviewCount; }
    public boolean isSentToCatalog() { return sentToCatalog; }
    public void setSentToCatalog(boolean sentToCatalog) { this.sentToCatalog = sentToCatalog; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void update(BigDecimal average, int reviewCount) {
        this.average = average;
        this.reviewCount = reviewCount;
        this.sentToCatalog = false;
    }
}
