package com.ujjaval.ecommerce.paymentservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

/** A code customers enter at checkout. It only ever reduces the item subtotal, never delivery or fees. */
@Entity
@Table(name = "discount_code", uniqueConstraints = @UniqueConstraint(name = "uk_discount_code", columnNames = "code"))
public class DiscountCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Upper case, letters, digits, dash and underscore. */
    @Column(nullable = false, length = 32)
    private String code;

    @Column(length = 200)
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private DiscountType type;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** Smallest item subtotal the code applies to, in cents (0: any). */
    @Column(nullable = false)
    private long minSubtotalCents;

    /** Null: no end date. */
    private Instant expiresAt;

    /** Null: unlimited. Counts orders placed with the code, across all customers. */
    private Integer usageLimit;

    /** Each email address can use the code once. */
    @Column(nullable = false)
    private boolean oncePerCustomer;

    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public DiscountType getType() { return type; }
    public void setType(DiscountType type) { this.type = type; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public long getMinSubtotalCents() { return minSubtotalCents; }
    public void setMinSubtotalCents(long minSubtotalCents) { this.minSubtotalCents = minSubtotalCents; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Integer getUsageLimit() { return usageLimit; }
    public void setUsageLimit(Integer usageLimit) { this.usageLimit = usageLimit; }
    public boolean isOncePerCustomer() { return oncePerCustomer; }
    public void setOncePerCustomer(boolean oncePerCustomer) { this.oncePerCustomer = oncePerCustomer; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
}
