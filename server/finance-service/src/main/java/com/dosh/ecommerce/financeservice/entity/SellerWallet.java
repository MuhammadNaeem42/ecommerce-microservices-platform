package com.dosh.ecommerce.financeservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** A shop's account with the store. Its balance is the sum of its ledger entries; this row is locked while it changes. */
@Entity
@Table(name = "finance_wallet")
public class SellerWallet {

    @Id
    private Long sellerId;

    @Column(length = 60)
    private String sellerName;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected SellerWallet() {
    }

    public SellerWallet(Long sellerId, String sellerName, String currency) {
        this.sellerId = sellerId;
        this.sellerName = sellerName;
        this.currency = currency;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    public void touch(String name) {
        if (name != null && !name.isBlank()) {
            sellerName = name.strip();
        }
        updatedAt = Instant.now();
    }

    public Long getSellerId() { return sellerId; }
    public String getSellerName() { return sellerName; }
    public String getCurrency() { return currency; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
