package com.dosh.ecommerce.financeservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * One movement on a shop's balance. Entries are never changed or deleted: a correction is another entry. Entries of
 * a package count once the package has settled; the others (adjustments, payouts) count at once.
 */
@Entity
@Table(name = "finance_ledger_entry", indexes = {
        @Index(columnList = "sellerId, createdAt"),
        @Index(columnList = "packageId"),
        @Index(columnList = "payoutId")})
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long sellerId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private EntryType type;

    /** Positive: owed to the shop; negative: owed to the store. */
    private long amountCents;

    @Column(nullable = false, length = 3)
    private String currency;

    /** The package (payment-service's sub-order id) it belongs to, if any. */
    private Long packageId;

    /** Which figure of the package it settles, such as SALE or REFUND:12, so a resend posts only the difference. */
    @Column(length = 40)
    private String sourceKey;

    private Long payoutId;

    /** The order and package, such as 18-2. */
    @Column(length = 30)
    private String orderReference;

    @Column(nullable = false, length = 300)
    private String description;

    @Column(nullable = false)
    private Instant createdAt;

    /** The admin or seller who made it; null when it came from an order. */
    @Column(length = 100)
    private String createdBy;

    protected LedgerEntry() {
    }

    public LedgerEntry(Long sellerId, EntryType type, long amountCents, String currency, Long packageId, String sourceKey,
                       Long payoutId, String orderReference, String description, String createdBy) {
        this.sellerId = sellerId;
        this.type = type;
        this.amountCents = amountCents;
        this.currency = currency;
        this.packageId = packageId;
        this.sourceKey = sourceKey;
        this.payoutId = payoutId;
        this.orderReference = orderReference;
        this.description = description.length() > 300 ? description.substring(0, 299) + "…" : description;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getSellerId() { return sellerId; }
    public EntryType getType() { return type; }
    public long getAmountCents() { return amountCents; }
    public String getCurrency() { return currency; }
    public Long getPackageId() { return packageId; }
    public String getSourceKey() { return sourceKey; }
    public Long getPayoutId() { return payoutId; }
    public String getOrderReference() { return orderReference; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
    public String getCreatedBy() { return createdBy; }
}
