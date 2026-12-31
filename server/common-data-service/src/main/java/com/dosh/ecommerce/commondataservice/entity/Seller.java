package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.BatchSize;

import java.time.Instant;

/**
 * The catalog's copy of a marketplace shop, kept up to date by seller-account-service (which owns shops). Products
 * with a seller are that shop's; products without one are the store's own.
 */
@Entity
@Table(name = "catalog_seller", uniqueConstraints = {
        @UniqueConstraint(name = "uk_catalog_seller_owner", columnNames = "owner_username"),
        @UniqueConstraint(name = "uk_catalog_seller_slug", columnNames = "slug")
})
@BatchSize(size = 50)
public class Seller {

    /** The shop's id in seller-account-service. */
    @Id
    private Long id;

    @Column(name = "owner_username", nullable = false, length = 100)
    private String ownerUsername;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(nullable = false, length = 70)
    private String slug;

    /** Approved and not suspended: its products can be shown and its owner can manage them. */
    @Column(nullable = false)
    private boolean active;

    /** On holiday: its products are hidden, but the seller can still change them. */
    private boolean onHoliday;

    /** The store has checked the shop's identity documents. */
    private boolean verified;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Seller() {
    }

    public Seller(Long id) {
        this.id = id;
    }

    /** Returns true when anything changed. */
    public boolean update(String ownerUsername, String name, String slug, boolean active, boolean onHoliday, boolean verified) {
        boolean changed = !ownerUsername.equals(this.ownerUsername) || !name.equals(this.name)
                || !slug.equals(this.slug) || active != this.active || onHoliday != this.onHoliday || verified != this.verified;
        if (changed) {
            this.ownerUsername = ownerUsername;
            this.name = name;
            this.slug = slug;
            this.active = active;
            this.onHoliday = onHoliday;
            this.verified = verified;
            this.updatedAt = Instant.now();
        }
        return changed;
    }

    /** Its products can be on sale: open and not on holiday. */
    public boolean isSelling() {
        return active && !onHoliday;
    }

    public Long getId() { return id; }
    public String getOwnerUsername() { return ownerUsername; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public boolean isActive() { return active; }
    public boolean isOnHoliday() { return onHoliday; }
    public boolean isVerified() { return verified; }
}
