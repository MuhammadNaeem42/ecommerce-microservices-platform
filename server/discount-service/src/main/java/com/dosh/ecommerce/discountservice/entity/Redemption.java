package com.dosh.ecommerce.discountservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** One order's use of a code. Counting these (not the orders) enforces usage limits inside this service. */
@Entity
@Table(name = "discount_redemption",
        uniqueConstraints = @UniqueConstraint(name = "uk_redemption_order", columnNames = "orderRef"),
        indexes = {
                @Index(name = "idx_redemption_code_status", columnList = "code, status"),
                @Index(name = "idx_redemption_email", columnList = "code, email"),
                @Index(name = "idx_redemption_username", columnList = "code, username")
        })
public class Redemption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** payment-service's order reference, e.g. order-42. */
    @Column(nullable = false, length = 40)
    private String orderRef;

    /** The code's name when it was used (kept if the code is deleted later). */
    @Column(nullable = false, length = 32)
    private String code;

    @Column(length = 254)
    private String email;

    @Column(length = 100)
    private String username;

    @Column(nullable = false)
    private long discountCents;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private RedemptionStatus status;

    private Instant holdUntil;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Redemption() {
    }

    public Redemption(String orderRef, String code, String email, String username, long discountCents) {
        this.orderRef = orderRef;
        this.code = code;
        this.email = email;
        this.username = username;
        this.discountCents = discountCents;
    }

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getOrderRef() { return orderRef; }
    public String getCode() { return code; }
    public String getEmail() { return email; }
    public String getUsername() { return username; }
    public long getDiscountCents() { return discountCents; }
    public RedemptionStatus getStatus() { return status; }
    public void setStatus(RedemptionStatus status) { this.status = status; }
    public Instant getHoldUntil() { return holdUntil; }
    public void setHoldUntil(Instant holdUntil) { this.holdUntil = holdUntil; }
}
