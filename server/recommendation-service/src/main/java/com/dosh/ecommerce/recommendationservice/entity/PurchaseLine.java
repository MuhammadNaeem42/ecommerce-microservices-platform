package com.dosh.ecommerce.recommendationservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * One product of one placed order, as reported by payment-service. Only the order reference, the product id and
 * the time are kept: no customer, address or price ever reaches this service.
 */
@Entity
@Table(name = "purchase_line",
        uniqueConstraints = @UniqueConstraint(name = "uk_purchase_line", columnNames = {"orderRef", "productId"}),
        indexes = @Index(name = "idx_purchase_line_product", columnList = "productId, orderRef"))
public class PurchaseLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String orderRef;

    @Column(nullable = false)
    private Long productId;

    @Column(nullable = false)
    private Instant placedAt;

    protected PurchaseLine() {
    }

    public PurchaseLine(String orderRef, Long productId, Instant placedAt) {
        this.orderRef = orderRef;
        this.productId = productId;
        this.placedAt = placedAt;
    }

    public Long getId() { return id; }
    public String getOrderRef() { return orderRef; }
    public Long getProductId() { return productId; }
    public Instant getPlacedAt() { return placedAt; }
}
