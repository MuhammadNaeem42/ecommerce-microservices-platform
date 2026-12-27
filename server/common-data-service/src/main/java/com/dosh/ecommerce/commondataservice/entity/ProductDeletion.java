package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * A deleted product that review-service and wishlist-service have not both heard about yet. Written in the same
 * transaction as the delete, so the news is never lost; removed once both services have answered.
 */
@Entity
@Table(name = "catalog_product_deletion")
public class ProductDeletion {

    @Id
    private Long productId;

    @Column(nullable = false)
    private Instant deletedAt;

    @Column(nullable = false)
    private boolean reviewsCleared;

    @Column(nullable = false)
    private boolean savedItemsCleared;

    protected ProductDeletion() {
    }

    public ProductDeletion(Long productId) {
        this.productId = productId;
        this.deletedAt = Instant.now();
    }

    public Long getProductId() { return productId; }
    public Instant getDeletedAt() { return deletedAt; }
    public boolean isReviewsCleared() { return reviewsCleared; }
    public void setReviewsCleared(boolean reviewsCleared) { this.reviewsCleared = reviewsCleared; }
    public boolean isSavedItemsCleared() { return savedItemsCleared; }
    public void setSavedItemsCleared(boolean savedItemsCleared) { this.savedItemsCleared = savedItemsCleared; }
}
