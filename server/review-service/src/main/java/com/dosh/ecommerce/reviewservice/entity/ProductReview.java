package com.dosh.ecommerce.reviewservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** A customer's rating and review of a product they received. One per customer and product. */
@Entity
@Table(name = "product_review",
        uniqueConstraints = @UniqueConstraint(name = "uk_review_product_user", columnNames = {"productId", "username"}),
        indexes = @Index(name = "idx_review_product_visible", columnList = "productId, hidden, createdAt"))
public class ProductReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The product in the catalog service. */
    @Column(nullable = false)
    private Long productId;

    /** The product's name when the review was last written, so admins can search reviews by product. */
    @Column(length = 200)
    private String productName;

    @Column(nullable = false, length = 100)
    private String username;

    /** Public name shown with the review ("First L."), copied from the sign-in token when it was written. */
    @Column(length = 80)
    private String authorName;

    @Column(nullable = false)
    private int rating;

    @Column(length = 120)
    private String title;

    @Column(length = 2000)
    private String body;

    /** Hidden by an admin: kept, but not shown or counted in the rating. */
    @Column(nullable = false)
    private boolean hidden;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected ProductReview() {
    }

    public ProductReview(Long productId, String username) {
        this.productId = productId;
        this.username = username;
    }

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public String getUsername() { return username; }
    public String getAuthorName() { return authorName == null ? "Customer" : authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }
    public int getRating() { return rating; }
    public void setRating(int rating) { this.rating = rating; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
