package com.dosh.ecommerce.wishlistservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** A product a signed-in customer saved for later. The product itself lives in the catalog service. */
@Entity
@Table(name = "wishlist_item",
        uniqueConstraints = @UniqueConstraint(name = "uk_wishlist_user_product", columnNames = {"username", "productId"}),
        indexes = {
                @Index(name = "idx_wishlist_user_created", columnList = "username, createdAt"),
                @Index(name = "idx_wishlist_product", columnList = "productId")
        })
public class WishlistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String username;

    @Column(nullable = false)
    private Long productId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected WishlistItem() {
    }

    public WishlistItem(String username, Long productId) {
        this.username = username;
        this.productId = productId;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public Long getProductId() { return productId; }
    public Instant getCreatedAt() { return createdAt; }
}
