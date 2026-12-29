package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * The store's staff were told that a product (or one colour/size of it) is running low. While the row exists they
 * are not told again; it is removed once the item is restocked above the threshold (or deleted or hidden), so the
 * next drop is announced. No foreign keys, like stock alerts: deleting a product must not be held up by this.
 */
@Entity
@Table(name = "catalog_low_stock_notice",
        uniqueConstraints = @UniqueConstraint(name = "uk_low_stock_notice", columnNames = {"product_id", "variant_key"}))
public class LowStockNotice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** The variant's id, or 0 for a product sold as one item. */
    @Column(name = "variant_key", nullable = false)
    private long variantKey;

    /** Stock when the email went out. */
    @Column(nullable = false)
    private int stock;

    @Column(nullable = false)
    private Instant notifiedAt;

    protected LowStockNotice() {
    }

    public LowStockNotice(Long productId, long variantKey, int stock) {
        this.productId = productId;
        this.variantKey = variantKey;
        this.stock = stock;
        this.notifiedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getProductId() { return productId; }
    public long getVariantKey() { return variantKey; }
    public int getStock() { return stock; }
    public Instant getNotifiedAt() { return notifiedAt; }

    public String key() {
        return productId + ":" + variantKey;
    }
}
