package com.ujjaval.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** A product a signed-in customer saved for later. */
@Entity
@Table(name = "catalog_wishlist_item",
        uniqueConstraints = @UniqueConstraint(name = "uk_wishlist_user_product", columnNames = {"username", "product_id"}),
        indexes = @Index(name = "idx_wishlist_user_created", columnList = "username, createdAt"))
public class WishlistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String username;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected WishlistItem() {
    }

    public WishlistItem(String username, Product product) {
        this.username = username;
        this.product = product;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public Product getProduct() { return product; }
    public Instant getCreatedAt() { return createdAt; }
}
