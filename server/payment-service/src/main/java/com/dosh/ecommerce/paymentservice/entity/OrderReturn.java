package com.dosh.ecommerce.paymentservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** A customer's request to send items of a delivered order back, and what the store decided. */
@Entity
@Table(name = "order_return", indexes = {
        @Index(name = "idx_order_return_order", columnList = "order_id"),
        @Index(name = "idx_order_return_status", columnList = "status")})
public class OrderReturn {

    @Embeddable
    public static class Line {
        @Column(name = "order_item_id", nullable = false)
        private Long orderItemId;
        @Column(nullable = false)
        private int quantity;

        protected Line() {
        }

        public Line(Long orderItemId, int quantity) {
            this.orderItemId = orderItemId;
            this.quantity = quantity;
        }

        public Long getOrderItemId() { return orderItemId; }
        public int getQuantity() { return quantity; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private CustomerOrder order;

    @Column(nullable = false, length = 50)
    private String username;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ReturnStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private ReturnReason reason;

    @Column(length = 500)
    private String customerNote;

    /** The store's answer: how to send the items back, or why the return was refused. */
    @Column(length = 500)
    private String storeNote;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "order_return_line", joinColumns = @JoinColumn(name = "return_id"))
    private List<Line> lines = new ArrayList<>();

    private Long refundCents;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private RestockStatus restock = RestockStatus.NOT_REQUESTED;

    @Column(length = 100)
    private String decidedBy;

    /** Emails already sent for this return, comma-separated (APPROVED, REJECTED, REFUNDED). */
    @Column(nullable = false, length = 60)
    private String emailed = "";

    /** Set with each decision; cleared once the customer's email about it is handed to notification-service. */
    @Column(nullable = false)
    private boolean emailPending;

    @Column(nullable = false)
    private Instant createdAt;
    private Instant decidedAt;
    private Instant refundedAt;

    protected OrderReturn() {
    }

    public OrderReturn(CustomerOrder order, String username, ReturnReason reason, String customerNote, List<Line> lines) {
        this.order = order;
        this.username = username;
        this.reason = reason;
        this.customerNote = customerNote;
        this.lines.addAll(lines);
        this.status = ReturnStatus.REQUESTED;
        this.createdAt = Instant.now();
    }

    public void decide(ReturnStatus status, String storeNote, String actor) {
        this.status = status;
        this.storeNote = storeNote;
        this.decidedBy = actor;
        this.decidedAt = Instant.now();
        this.emailPending = true;
    }

    public void markRefunded(long refundCents, boolean restock, String actor) {
        this.status = ReturnStatus.REFUNDED;
        this.refundCents = refundCents;
        this.restock = restock ? RestockStatus.PENDING : RestockStatus.NOT_REQUESTED;
        this.refundedAt = Instant.now();
        this.emailPending = true;
        if (decidedAt == null) {
            decidedAt = refundedAt;
            decidedBy = actor;
        }
    }

    public Long getId() { return id; }
    public long getVersion() { return version; }
    public CustomerOrder getOrder() { return order; }
    public String getUsername() { return username; }
    public ReturnStatus getStatus() { return status; }
    public void setStatus(ReturnStatus status) { this.status = status; }
    public ReturnReason getReason() { return reason; }
    public String getCustomerNote() { return customerNote; }
    public String getStoreNote() { return storeNote; }
    public List<Line> getLines() { return lines; }
    public Long getRefundCents() { return refundCents; }
    public RestockStatus getRestock() { return restock; }
    public void setRestock(RestockStatus restock) { this.restock = restock; }
    public String getDecidedBy() { return decidedBy; }
    public String getEmailed() { return emailed; }
    public void setEmailed(String emailed) { this.emailed = emailed; }
    public boolean isEmailPending() { return emailPending; }
    public void setEmailPending(boolean emailPending) { this.emailPending = emailPending; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDecidedAt() { return decidedAt; }
    public Instant getRefundedAt() { return refundedAt; }
}
