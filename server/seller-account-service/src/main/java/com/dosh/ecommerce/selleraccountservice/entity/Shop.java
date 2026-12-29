package com.dosh.ecommerce.selleraccountservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * A seller's shop on the marketplace: one per account. The catalog keeps its own copy of the name, address (slug) and
 * whether it is open, sent by the outbox job (syncRound / syncedRound), as are the emails to the seller (pendingEmail)
 * and to the store's admins about a new application.
 */
@Entity
@Table(name = "seller_shop",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_shop_owner", columnNames = "owner_username"),
                @UniqueConstraint(name = "uk_shop_name", columnNames = "name"),
                @UniqueConstraint(name = "uk_shop_slug", columnNames = "slug")
        },
        indexes = @Index(name = "idx_shop_status", columnList = "status, created_at"))
public class Shop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_username", nullable = false, length = 100)
    private String ownerUsername;

    private Long ownerUserId;

    @Column(nullable = false, length = 60)
    private String name;

    /** The shop page's address (/shops/{slug}); kept when the name changes, so links keep working. */
    @Column(nullable = false, length = 70)
    private String slug;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false, length = 254)
    private String contactEmail;

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ShopStatus status;

    /** Why it was rejected or suspended, shown to the seller. */
    @Column(length = 500)
    private String statusNote;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    private Instant updatedAt;
    private Instant decidedAt;
    @Column(length = 100)
    private String decidedBy;

    /** Bumped on every change the catalog must hear about; the catalog has it once syncedRound catches up. */
    private int syncRound;
    private int syncedRound;

    /** The email the seller is still owed (APPROVED, REJECTED, SUSPENDED or REINSTATED), or null. */
    @Column(length = 12)
    private String pendingEmail;
    /** The reason given with that email, kept as it was decided (the shop's own note can change before it's sent). */
    @Column(length = 500)
    private String emailNote;
    /** Bumped with every email, so each has its own key. */
    private int emailRound;

    /** The store's admins are still to hear about this application (applicationRound: which one). */
    private boolean adminEmailPending;
    private int applicationRound;

    protected Shop() {
    }

    public Shop(String ownerUsername, Long ownerUserId, String slug) {
        this.ownerUsername = ownerUsername;
        this.ownerUserId = ownerUserId;
        this.slug = slug;
    }

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    /** The catalog must hear about this change. */
    public void changed() {
        syncRound++;
    }

    /** status: the new status; email: what the seller is told (null for nothing); note: shown to the seller. */
    public void decide(ShopStatus status, String email, String note, String admin) {
        this.status = status;
        this.statusNote = note;
        this.decidedAt = Instant.now();
        this.decidedBy = admin;
        changed();
        if (email != null) {
            this.pendingEmail = email;
            this.emailNote = note;
            this.emailRound++;
        }
    }

    /** A new application, or a rejected one sent again. */
    public void apply(String name, String description, String contactEmail) {
        this.name = name;
        this.description = description;
        this.contactEmail = contactEmail;
        this.status = ShopStatus.PENDING;
        this.statusNote = null;
        this.decidedAt = null;
        this.decidedBy = null;
        this.adminEmailPending = true;
        this.applicationRound++;
        changed();
    }

    public void edit(String name, String description, String contactEmail) {
        if (!name.equals(this.name)) {
            changed();
        }
        this.name = name;
        this.description = description;
        this.contactEmail = contactEmail;
    }

    public boolean needsSync() { return syncedRound < syncRound; }

    public Long getId() { return id; }
    public String getOwnerUsername() { return ownerUsername; }
    public Long getOwnerUserId() { return ownerUserId; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public String getDescription() { return description; }
    public String getContactEmail() { return contactEmail; }
    public ShopStatus getStatus() { return status; }
    public String getStatusNote() { return statusNote; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecidedBy() { return decidedBy; }
    public int getSyncRound() { return syncRound; }
    public String getPendingEmail() { return pendingEmail; }
    public int getEmailRound() { return emailRound; }
    public String getEmailNote() { return emailNote; }
    public boolean isAdminEmailPending() { return adminEmailPending; }
    public int getApplicationRound() { return applicationRound; }
}
