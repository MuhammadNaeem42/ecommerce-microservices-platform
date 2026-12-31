package com.dosh.ecommerce.selleraccountservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;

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

    // ---- the shop's page ----

    @Column(length = 500)
    private String logoUrl;

    @Column(length = 500)
    private String bannerUrl;

    @Column(length = 2000)
    private String shippingPolicy;

    @Column(length = 2000)
    private String returnPolicy;

    // ---- holiday: products hidden until the seller is back (they can still change them) ----

    private boolean onHoliday;

    /** The day the shop opens again by itself (null: when the seller ends the holiday). */
    private LocalDate holidayBackOn;

    @Column(length = 300)
    private String holidayMessage;

    // ---- verification (identity documents) ----

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 12)
    private VerificationStatus verification;

    @Column(length = 500)
    private String verificationNote;

    private Instant verificationDecidedAt;

    @Column(length = 100)
    private String verificationDecidedBy;

    /** The seller's email about the store's decision on the documents, still to send (and which decision). */
    @Column(length = 24)
    private String pendingVerificationEmail;
    private int verificationEmailRound;

    /** The admins are still to hear about documents sent for checking (verificationRound: which time). */
    private boolean verificationAdminPending;
    private int verificationRound;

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

    /** The shop's logo, banner and policies (each null to remove it). */
    public void profile(String logoUrl, String bannerUrl, String shippingPolicy, String returnPolicy) {
        this.logoUrl = logoUrl;
        this.bannerUrl = bannerUrl;
        this.shippingPolicy = shippingPolicy;
        this.returnPolicy = returnPolicy;
    }

    public void startHoliday(LocalDate backOn, String message) {
        if (!onHoliday) {
            changed();
        }
        this.onHoliday = true;
        this.holidayBackOn = backOn;
        this.holidayMessage = message;
    }

    public void endHoliday() {
        if (onHoliday) {
            changed();
        }
        this.onHoliday = false;
        this.holidayBackOn = null;
        this.holidayMessage = null;
    }

    /** The documents are sent for checking; the admins are told. */
    public void submitVerification() {
        this.verification = VerificationStatus.SUBMITTED;
        this.verificationNote = null;
        this.verificationDecidedAt = null;
        this.verificationDecidedBy = null;
        this.verificationAdminPending = true;
        this.verificationRound++;
    }

    /** The store's decision on the documents (VERIFIED or REJECTED with a note); the seller is told. */
    public void decideVerification(VerificationStatus decision, String note, String admin) {
        this.verification = decision;
        this.verificationNote = note;
        this.verificationDecidedAt = Instant.now();
        this.verificationDecidedBy = admin;
        this.pendingVerificationEmail = decision == VerificationStatus.VERIFIED ? "VERIFIED" : "VERIFICATION_REJECTED";
        this.verificationEmailRound++;
        changed(); // the catalog shows a verified badge
    }

    public boolean isVerified() { return verification == VerificationStatus.VERIFIED; }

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
    public String getLogoUrl() { return logoUrl; }
    public String getBannerUrl() { return bannerUrl; }
    public String getShippingPolicy() { return shippingPolicy; }
    public String getReturnPolicy() { return returnPolicy; }
    public boolean isOnHoliday() { return onHoliday; }
    public LocalDate getHolidayBackOn() { return holidayBackOn; }
    public String getHolidayMessage() { return holidayMessage; }
    public VerificationStatus getVerification() { return verification == null ? VerificationStatus.NONE : verification; }
    public String getVerificationNote() { return verificationNote; }
    public Instant getVerificationDecidedAt() { return verificationDecidedAt; }
    public String getVerificationDecidedBy() { return verificationDecidedBy; }
    public String getPendingVerificationEmail() { return pendingVerificationEmail; }
    public int getVerificationEmailRound() { return verificationEmailRound; }
    public boolean isVerificationAdminPending() { return verificationAdminPending; }
    public int getVerificationRound() { return verificationRound; }
}
