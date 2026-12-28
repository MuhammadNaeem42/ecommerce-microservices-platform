package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Someone asked to be emailed when a sold-out product, or one colour/size of it, is back in stock. One email is
 * sent; asking again afterwards starts a new wait. No foreign keys: deleting a product must not be held up by
 * the people waiting for it (their alerts are dropped by the job instead).
 */
@Entity
@Table(name = "catalog_stock_alert",
        uniqueConstraints = @UniqueConstraint(name = "uk_stock_alert", columnNames = {"product_id", "variant_key", "email"}),
        indexes = {
                @Index(name = "idx_stock_alert_pending", columnList = "notified_at, product_id"),
                @Index(name = "idx_stock_alert_email", columnList = "email")
        })
public class StockAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** The colour/size wanted; null for the product as a whole (any size). */
    @Column(name = "variant_id")
    private Long variantId;

    /** variantId, or 0 for the whole product: part of the unique key, as MySQL lets NULLs repeat there. */
    @Column(name = "variant_key", nullable = false)
    private long variantKey;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(name = "notified_at")
    private Instant notifiedAt;

    /** How many times this wait was started again after an email; part of the email's key. */
    @Column(nullable = false)
    private int round;

    protected StockAlert() {
    }

    public StockAlert(Long productId, Long variantId, String email) {
        this.productId = productId;
        this.variantId = variantId;
        this.variantKey = variantId == null ? 0 : variantId;
        this.email = email;
        this.createdAt = Instant.now();
    }

    /** Asked again after the last email: wait for the next time it comes back. */
    public void renew() {
        this.createdAt = Instant.now();
        this.notifiedAt = null;
        this.round++;
    }

    public void markNotified() {
        this.notifiedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public Long getVariantId() { return variantId; }
    public String getEmail() { return email; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getNotifiedAt() { return notifiedAt; }
    public int getRound() { return round; }
}
