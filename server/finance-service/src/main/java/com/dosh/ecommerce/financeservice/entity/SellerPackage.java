package com.dosh.ecommerce.financeservice.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A shop's package as payment-service last described it, with the commission worked out here. Its ledger entries
 * count towards the shop's available balance once it has settled: delivered, the return window over and no return
 * still open.
 */
@Entity
@Table(name = "finance_package", indexes = @Index(columnList = "sellerId, settlesAt"))
public class SellerPackage {

    /** payment-service's sub-order id. */
    @Id
    private Long subOrderId;

    @Column(nullable = false)
    private Long orderId;

    @Column(nullable = false, length = 30)
    private String reference;

    @Column(nullable = false)
    private Long sellerId;

    @Column(length = 60)
    private String sellerName;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 30)
    private String paymentMethod;

    @Column(nullable = false, length = 20)
    private String status;

    private Instant placedAt;
    private Instant deliveredAt;
    private Instant settlesAt;
    private boolean held;

    private long itemsCents;
    private long discountCents;
    private long deliveryCents;
    private long cashCollectedCents;
    private long commissionCents;
    private long refundedCents;

    @OneToMany(mappedBy = "pkg", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("id")
    private List<SellerPackageLine> lines = new ArrayList<>();

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected SellerPackage() {
    }

    public SellerPackage(Long subOrderId) {
        this.subOrderId = subOrderId;
    }

    /** Settled: what it earned can be paid out. */
    public boolean isSettled(Instant now) {
        return !held && settlesAt != null && !settlesAt.isAfter(now);
    }

    public void describe(Long orderId, String reference, Long sellerId, String sellerName, String currency,
                         String paymentMethod, String status, Instant placedAt, Instant deliveredAt, Instant settlesAt,
                         boolean held, long itemsCents, long discountCents, long deliveryCents, long cashCollectedCents) {
        this.orderId = orderId;
        this.reference = reference;
        this.sellerId = sellerId;
        this.sellerName = sellerName;
        this.currency = currency;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.placedAt = placedAt;
        this.deliveredAt = deliveredAt;
        this.settlesAt = settlesAt;
        this.held = held;
        this.itemsCents = itemsCents;
        this.discountCents = discountCents;
        this.deliveryCents = deliveryCents;
        this.cashCollectedCents = cashCollectedCents;
        this.updatedAt = Instant.now();
    }

    public void setTotals(long commissionCents, long refundedCents) {
        this.commissionCents = commissionCents;
        this.refundedCents = refundedCents;
    }

    public void replaceLines(List<SellerPackageLine> fresh) {
        lines.clear();
        for (SellerPackageLine line : fresh) {
            line.attach(this);
            lines.add(line);
        }
    }

    public Long getSubOrderId() { return subOrderId; }
    public Long getOrderId() { return orderId; }
    public String getReference() { return reference; }
    public Long getSellerId() { return sellerId; }
    public String getSellerName() { return sellerName; }
    public String getCurrency() { return currency; }
    public String getPaymentMethod() { return paymentMethod; }
    public String getStatus() { return status; }
    public Instant getPlacedAt() { return placedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public Instant getSettlesAt() { return settlesAt; }
    public boolean isHeld() { return held; }
    public long getItemsCents() { return itemsCents; }
    public long getDiscountCents() { return discountCents; }
    public long getDeliveryCents() { return deliveryCents; }
    public long getCashCollectedCents() { return cashCollectedCents; }
    public long getCommissionCents() { return commissionCents; }
    public long getRefundedCents() { return refundedCents; }
    public List<SellerPackageLine> getLines() { return lines; }
    public Instant getUpdatedAt() { return updatedAt; }
}
