package com.dosh.ecommerce.paymentservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "customer_order_refund")
public class OrderRefund {

    public enum Status { PENDING, SUCCEEDED, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private CustomerOrder order;

    private long amountCents;

    @Column(length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;

    private String stripeRefundId;

    @Column(length = 500)
    private String failureMessage;

    /** Admin username, or "system" for automatic refunds. */
    private String createdBy;

    /** The customer return this refund pays for, if any: a return is never refunded twice. */
    @Column(name = "return_id")
    private Long returnId;

    private Instant createdAt;

    protected OrderRefund() {
    }

    public OrderRefund(CustomerOrder order, long amountCents, String reason, String createdBy) {
        this.order = order;
        this.amountCents = amountCents;
        this.reason = reason;
        this.createdBy = createdBy;
        this.status = Status.PENDING;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public CustomerOrder getOrder() { return order; }
    public long getAmountCents() { return amountCents; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public String getStripeRefundId() { return stripeRefundId; }
    public void setStripeRefundId(String stripeRefundId) { this.stripeRefundId = stripeRefundId; }
    public String getFailureMessage() { return failureMessage; }
    public void setFailureMessage(String failureMessage) { this.failureMessage = failureMessage; }
    public String getCreatedBy() { return createdBy; }
    public Long getReturnId() { return returnId; }
    public void setReturnId(Long returnId) { this.returnId = returnId; }
    public Instant getCreatedAt() { return createdAt; }
}
