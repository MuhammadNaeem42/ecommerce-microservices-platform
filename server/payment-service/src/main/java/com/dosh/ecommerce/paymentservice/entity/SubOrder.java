package com.dosh.ecommerce.paymentservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * One seller's part of an order: the items that seller sends in one package, with its own status and tracking.
 * sellerId null is the store's own items. Every order has at least one; the order's fulfilment status is worked out
 * from its sub-orders (see CustomerOrder#syncFulfillment).
 */
@Entity
@Table(name = "customer_sub_order",
        uniqueConstraints = @UniqueConstraint(name = "uk_sub_order_number", columnNames = {"order_id", "package_no"}),
        indexes = {
                @Index(name = "idx_sub_order_seller", columnList = "sellerId, status"),
                @Index(name = "idx_sub_order_restock", columnList = "status, restocked")
        })
public class SubOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private CustomerOrder order;

    /** 1, 2, ... within the order: the store's own package first, then the sellers' by name. */
    @Column(name = "package_no", nullable = false)
    private int number;

    /** The shop (marketplace seller id), copied at checkout like the product names; null for the store itself. */
    private Long sellerId;
    @Column(length = 60)
    private String sellerName;
    @Column(length = 70)
    private String sellerSlug;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private SubOrderStatus status;

    /** The items' total, and the part of the order's discount that falls on them (shared by value). */
    private long subtotalCents;
    private long discountCents;
    /**
     * When rejected: what the customer got back (card) or no longer owes (cash on delivery, taken off the total).
     * Null otherwise.
     */
    private Long refundCents;

    @Column(length = 100)
    private String carrier;
    @Column(length = 100)
    private String trackingNumber;
    /** Why the seller or the store rejected it, shown to the customer. */
    @Column(length = 500)
    private String rejectReason;
    /** Who rejected it (the seller's or an admin's username). */
    @Column(length = 100)
    private String closedBy;

    private Instant createdAt;
    private Instant acceptedAt;
    private Instant packedAt;
    private Instant shippedAt;
    private Instant deliveredAt;
    /** When it was rejected or cancelled. */
    private Instant closedAt;

    /*
     * Written only by the background jobs, with their own update queries (never by a save of this entity), so a
     * seller saving the package at the same moment cannot put an old value back.
     */
    /** A rejected package's items were put back in stock (true), or there was nothing to put back (false). */
    @Column(updatable = false)
    private Boolean restocked;
    /** Emails sent to the customer about this package alone, e.g. "SHIPPED" (orders of more than one package). */
    @Column(length = 40, updatable = false)
    private String customerEmailed;
    /** Emails sent to the seller about it, e.g. "NEW,CANCELLED". */
    @Column(length = 40, updatable = false)
    private String sellerEmailed;

    /** Fingerprint of the earnings finance-service last accepted for this package (outbox only; null: never sent). */
    @Column(length = 64, updatable = false)
    private String financeState;

    protected SubOrder() {
    }

    public SubOrder(int number, Long sellerId, String sellerName, String sellerSlug) {
        this.number = number;
        this.sellerId = sellerId;
        this.sellerName = sellerName;
        this.sellerSlug = sellerSlug;
        this.status = SubOrderStatus.NEW;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (customerEmailed == null) {
            customerEmailed = "";
        }
        if (sellerEmailed == null) {
            sellerEmailed = "";
        }
    }

    /** Moves it on (or, for an admin, back), keeping the dates of the steps it has reached and clearing the rest. */
    public void moveTo(SubOrderStatus next, Instant now) {
        if (!next.isLive()) {
            throw new IllegalArgumentException("Use reject() or cancel()");
        }
        status = next;
        int rank = next.ordinal();
        acceptedAt = rank >= SubOrderStatus.ACCEPTED.ordinal() ? orNow(acceptedAt, now) : null;
        packedAt = rank >= SubOrderStatus.PACKED.ordinal() ? orNow(packedAt, now) : null;
        shippedAt = rank >= SubOrderStatus.SHIPPED.ordinal() ? orNow(shippedAt, now) : null;
        deliveredAt = rank >= SubOrderStatus.DELIVERED.ordinal() ? orNow(deliveredAt, now) : null;
    }

    public void reject(String reason, String by, Instant now) {
        status = SubOrderStatus.REJECTED;
        rejectReason = reason;
        closedBy = by;
        closedAt = now;
    }

    public void cancel(Instant now) {
        status = SubOrderStatus.CANCELLED;
        closedAt = now;
    }

    private static Instant orNow(Instant value, Instant now) {
        return value == null ? now : value;
    }

    public boolean isLive() {
        return status.isLive();
    }

    /** "16-2": the order number and the package's number in it. */
    public String reference() {
        return order.getId() + "-" + number;
    }

    /** What the items cost the customer after their share of the discount. */
    public long netCents() {
        return subtotalCents - discountCents;
    }

    public Long getId() { return id; }
    public long getVersion() { return version; }
    public CustomerOrder getOrder() { return order; }
    void setOrder(CustomerOrder order) { this.order = order; }
    public int getNumber() { return number; }
    public Long getSellerId() { return sellerId; }
    public String getSellerName() { return sellerName; }
    public String getSellerSlug() { return sellerSlug; }
    public SubOrderStatus getStatus() { return status; }
    public long getSubtotalCents() { return subtotalCents; }
    public void setSubtotalCents(long subtotalCents) { this.subtotalCents = subtotalCents; }
    public long getDiscountCents() { return discountCents; }
    public void setDiscountCents(long discountCents) { this.discountCents = discountCents; }
    public Long getRefundCents() { return refundCents; }
    public void setRefundCents(Long refundCents) { this.refundCents = refundCents; }
    public String getCarrier() { return carrier; }
    public void setCarrier(String carrier) { this.carrier = carrier; }
    public String getTrackingNumber() { return trackingNumber; }
    public void setTrackingNumber(String trackingNumber) { this.trackingNumber = trackingNumber; }
    public String getRejectReason() { return rejectReason; }
    public String getClosedBy() { return closedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public Instant getPackedAt() { return packedAt; }
    public Instant getShippedAt() { return shippedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public Instant getClosedAt() { return closedAt; }
    public Boolean getRestocked() { return restocked; }
    public String getCustomerEmailed() { return customerEmailed; }
    public String getSellerEmailed() { return sellerEmailed; }

    /** The order's items in this package. */
    public java.util.List<OrderItem> getItems() {
        return order.getItems().stream().filter(i -> i.belongsTo(this)).toList();
    }

    public String getFinanceState() { return financeState; }
}
