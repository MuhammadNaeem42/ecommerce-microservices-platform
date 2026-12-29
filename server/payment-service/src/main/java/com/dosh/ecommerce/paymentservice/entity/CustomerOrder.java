package com.dosh.ecommerce.paymentservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "customer_order", indexes = {
        @Index(name = "idx_order_payment_intent", columnList = "paymentIntentId", unique = true),
        @Index(name = "idx_order_username", columnList = "username, createdAt"),
        @Index(name = "idx_order_paid_at", columnList = "paidAt"),
        @Index(name = "idx_order_discount_code", columnList = "discountCode"),
        @Index(name = "idx_order_events_pending", columnList = "eventsPending")
})
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private long version;

    // Statuses are stored as VARCHAR, not a native MySQL ENUM, so new values (CASH_DUE) can be added later;
    // Hibernate's schema update converts columns created as ENUM by older versions.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 30)
    private PaymentStatus paymentStatus;

    /** Null on orders placed before cash on delivery existed; those were all card orders. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private FulfillmentStatus fulfillmentStatus;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private StockStatus stockStatus;

    /** Signed-in customer, or null for a guest checkout. */
    @Column(length = 100)
    private String username;

    @Column(nullable = false)
    private String customerEmail;

    private String firstName;
    private String lastName;
    private String addressLine1;
    private String addressLine2;
    private String city;
    @Column(length = 2)
    private String stateCode;
    @Column(length = 10)
    private String zipCode;
    @Column(length = 20)
    private String phoneNumber;

    @Column(length = 20)
    private String shippingOption;
    private String deliveryType;

    private long subtotalCents;
    private long deliveryChargeCents;
    /** Cash on delivery handling fee; null on older orders. */
    private Long paymentFeeCents;
    /** Discount code used (as typed by the admin when created) and what it took off the subtotal. */
    @Column(length = 32)
    private String discountCode;
    private Long discountCents;
    private long totalCents;
    /** Sum of successful and pending refunds; Stripe webhooks keep it in step with the dashboard. */
    private long refundedCents;
    @Column(length = 3)
    private String currency;

    @Column(length = 100)
    private String paymentIntentId;
    private String chargeId;
    private String balanceTransactionId;
    @Column(length = 1000)
    private String receiptUrl;
    private String cardBrand;
    @Column(length = 4)
    private String cardLast4;
    private Long cardExpMonth;
    private Long cardExpYear;
    @Column(length = 500)
    private String failureReason;

    private String carrier;
    private String trackingNumber;
    @Column(length = 500)
    private String cancelReason;

    /**
     * Outbox for OrderEvents: true when the other services may not know the order's latest state. Set on every
     * change, cleared by OrderEvents. Null (orders from before this column existed) counts as pending.
     */
    private Boolean eventsPending;
    /** What recommendation-service was last told: INCLUDED, EXCLUDED, or null for nothing yet. */
    @Column(length = 10)
    private String publishedRecoState;
    /** What discount-service last knew of the code's use: HELD, CONFIRMED, RELEASED, or null. */
    @Column(length = 10)
    private String publishedDiscountState;
    /**
     * Emails handed to notification-service so far, e.g. "PLACED,SHIPPED". Null for orders from before emails
     * existed: those are never emailed, so nobody gets a confirmation for an old order.
     */
    @Column(length = 40)
    private String emailed;
    /**
     * True for orders placed since the "delivered" email exists; null for older ones, which never get it, so an old
     * order touched later (a refund, say) does not announce a delivery from weeks ago.
     */
    private Boolean deliveredEmail;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @org.hibernate.annotations.BatchSize(size = 100) // lists and the export load items for many orders at once
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();

    /**
     * One package per seller (the store's own items are one too), loaded with a second query: two lists cannot be
     * fetched in one join.
     */
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @org.hibernate.annotations.Fetch(org.hibernate.annotations.FetchMode.SELECT)
    @org.hibernate.annotations.BatchSize(size = 100)
    @OrderBy("number")
    private List<SubOrder> subOrders = new ArrayList<>();

    private Instant createdAt;
    private Instant updatedAt;
    private Instant paidAt;
    private Instant shippedAt;
    private Instant deliveredAt;
    private Instant cancelledAt;

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
        eventsPending = true;
        if (emailed == null) {
            emailed = "";
        }
        if (deliveredEmail == null) {
            deliveredEmail = true;
        }
        if (fulfillmentStatus == null) {
            fulfillmentStatus = FulfillmentStatus.UNFULFILLED;
        }
        if (stockStatus == null) {
            stockStatus = StockStatus.NOT_RESERVED;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
        eventsPending = true;
    }

    public void addItem(OrderItem item) {
        item.setOrder(this);
        items.add(item);
    }

    public void addSubOrder(SubOrder subOrder) {
        subOrder.setOrder(this);
        subOrders.add(subOrder);
    }

    public List<SubOrder> getSubOrders() { return subOrders; }

    public java.util.Optional<SubOrder> subOrder(Long id) {
        return subOrders.stream().filter(s -> s.getId().equals(id)).findFirst();
    }

    /** The package an item is sent in (looked up here, where the packages are loaded, not through the item). */
    public java.util.Optional<SubOrder> packageOf(OrderItem item) {
        return subOrders.stream().filter(item::belongsTo).findFirst();
    }

    /** Packages still being sent (not rejected or cancelled). */
    public List<SubOrder> liveSubOrders() {
        return subOrders.stream().filter(SubOrder::isLive).toList();
    }

    /** Sent in more than one package: each gets its own shipping emails. */
    public boolean isSplit() {
        return subOrders.size() > 1;
    }

    /**
     * Marks the order changed even when none of its own columns did (a package moved on), so OrderEvents looks at it
     * again and anyone holding an older copy cannot save over it.
     */
    public void touch() {
        updatedAt = Instant.now();
        eventsPending = true;
    }

    /**
     * Works the order's status out from its packages: delivered once every package still being sent is delivered,
     * shipped once all have left, being prepared as soon as one is accepted, and cancelled when none is left. The
     * order's carrier and tracking number are its package's when it has only one.
     */
    public void syncFulfillment() {
        if (subOrders.isEmpty()) {
            return; // an order from before packages; filled in at startup
        }
        touch();
        List<SubOrder> live = liveSubOrders();
        if (live.isEmpty()) {
            fulfillmentStatus = FulfillmentStatus.CANCELLED;
            if (cancelledAt == null) {
                cancelledAt = Instant.now();
            }
            return;
        }
        boolean allDelivered = live.stream().allMatch(s -> s.getStatus() == SubOrderStatus.DELIVERED);
        boolean allSent = live.stream().allMatch(s -> s.getStatus().isSent());
        boolean started = live.stream().anyMatch(s -> s.getStatus() != SubOrderStatus.NEW);
        fulfillmentStatus = allDelivered ? FulfillmentStatus.DELIVERED : allSent ? FulfillmentStatus.SHIPPED
                : started ? FulfillmentStatus.PROCESSING : FulfillmentStatus.UNFULFILLED;
        shippedAt = live.stream().map(SubOrder::getShippedAt).filter(java.util.Objects::nonNull).min(Instant::compareTo).orElse(null);
        deliveredAt = allDelivered ? live.stream().map(SubOrder::getDeliveredAt).filter(java.util.Objects::nonNull)
                .max(Instant::compareTo).orElse(null) : null;
        SubOrder only = live.size() == 1 ? live.getFirst() : null;
        carrier = only == null ? null : only.getCarrier();
        trackingNumber = only == null ? null : only.getTrackingNumber();
    }

    /** Cancels the whole order: every package still being sent stops too. */
    public void cancelAll(String reason, Instant now) {
        liveSubOrders().forEach(s -> s.cancel(now));
        fulfillmentStatus = FulfillmentStatus.CANCELLED;
        cancelReason = reason;
        cancelledAt = now;
        touch();
    }

    /**
     * A cash on delivery package was rejected before anything was paid: its items, less their share of the discount,
     * come off what the customer owes.
     */
    public void takeOffBill(SubOrder subOrder) {
        subtotalCents -= subOrder.getSubtotalCents();
        discountCents = getDiscountCents() - subOrder.getDiscountCents();
        totalCents -= subOrder.netCents();
    }

    public long refundableCents() {
        return Math.max(0, totalCents - refundedCents);
    }

    public String stockReference() {
        return "order-" + id;
    }

    public Long getId() { return id; }
    public PaymentStatus getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(PaymentStatus paymentStatus) { this.paymentStatus = paymentStatus; }
    public PaymentMethod getPaymentMethod() { return paymentMethod == null ? PaymentMethod.CARD : paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }
    public boolean isCashOnDelivery() { return getPaymentMethod() == PaymentMethod.CASH_ON_DELIVERY; }
    public FulfillmentStatus getFulfillmentStatus() { return fulfillmentStatus == null ? FulfillmentStatus.UNFULFILLED : fulfillmentStatus; }
    public void setFulfillmentStatus(FulfillmentStatus fulfillmentStatus) { this.fulfillmentStatus = fulfillmentStatus; }
    public StockStatus getStockStatus() { return stockStatus == null ? StockStatus.NOT_RESERVED : stockStatus; }
    public void setStockStatus(StockStatus stockStatus) { this.stockStatus = stockStatus; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }
    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public String getAddressLine1() { return addressLine1; }
    public void setAddressLine1(String addressLine1) { this.addressLine1 = addressLine1; }
    public String getAddressLine2() { return addressLine2; }
    public void setAddressLine2(String addressLine2) { this.addressLine2 = addressLine2; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getStateCode() { return stateCode; }
    public void setStateCode(String stateCode) { this.stateCode = stateCode; }
    public String getZipCode() { return zipCode; }
    public void setZipCode(String zipCode) { this.zipCode = zipCode; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public String getShippingOption() { return shippingOption; }
    public void setShippingOption(String shippingOption) { this.shippingOption = shippingOption; }
    public String getDeliveryType() { return deliveryType; }
    public void setDeliveryType(String deliveryType) { this.deliveryType = deliveryType; }
    public long getSubtotalCents() { return subtotalCents; }
    public void setSubtotalCents(long subtotalCents) { this.subtotalCents = subtotalCents; }
    public long getDeliveryChargeCents() { return deliveryChargeCents; }
    public void setDeliveryChargeCents(long deliveryChargeCents) { this.deliveryChargeCents = deliveryChargeCents; }
    public long getPaymentFeeCents() { return paymentFeeCents == null ? 0 : paymentFeeCents; }
    public String getDiscountCode() { return discountCode; }
    public long getDiscountCents() { return discountCents == null ? 0 : discountCents; }
    public void setDiscount(String code, long cents) { this.discountCode = code; this.discountCents = cents; }
    public void setPaymentFeeCents(long paymentFeeCents) { this.paymentFeeCents = paymentFeeCents; }
    public long getTotalCents() { return totalCents; }
    public void setTotalCents(long totalCents) { this.totalCents = totalCents; }
    public long getRefundedCents() { return refundedCents; }
    public void setRefundedCents(long refundedCents) { this.refundedCents = refundedCents; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getPaymentIntentId() { return paymentIntentId; }
    public void setPaymentIntentId(String paymentIntentId) { this.paymentIntentId = paymentIntentId; }
    public String getChargeId() { return chargeId; }
    public void setChargeId(String chargeId) { this.chargeId = chargeId; }
    public String getBalanceTransactionId() { return balanceTransactionId; }
    public void setBalanceTransactionId(String balanceTransactionId) { this.balanceTransactionId = balanceTransactionId; }
    public String getReceiptUrl() { return receiptUrl; }
    public void setReceiptUrl(String receiptUrl) { this.receiptUrl = receiptUrl; }
    public String getCardBrand() { return cardBrand; }
    public void setCardBrand(String cardBrand) { this.cardBrand = cardBrand; }
    public String getCardLast4() { return cardLast4; }
    public void setCardLast4(String cardLast4) { this.cardLast4 = cardLast4; }
    public Long getCardExpMonth() { return cardExpMonth; }
    public void setCardExpMonth(Long cardExpMonth) { this.cardExpMonth = cardExpMonth; }
    public Long getCardExpYear() { return cardExpYear; }
    public void setCardExpYear(Long cardExpYear) { this.cardExpYear = cardExpYear; }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public String getCarrier() { return carrier; }
    public void setCarrier(String carrier) { this.carrier = carrier; }
    public String getTrackingNumber() { return trackingNumber; }
    public void setTrackingNumber(String trackingNumber) { this.trackingNumber = trackingNumber; }
    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String cancelReason) { this.cancelReason = cancelReason; }
    public List<OrderItem> getItems() { return items; }
    public long getVersion() { return version; }
    public boolean isEventsPending() { return eventsPending == null || eventsPending; }
    public String getPublishedRecoState() { return publishedRecoState; }
    public String getPublishedDiscountState() { return publishedDiscountState; }
    public String getEmailed() { return emailed; }
    public boolean wantsDeliveredEmail() { return Boolean.TRUE.equals(deliveredEmail); }
    public void setPublishedDiscountState(String state) { this.publishedDiscountState = state; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getPaidAt() { return paidAt; }
    public void setPaidAt(Instant paidAt) { this.paidAt = paidAt; }
    public Instant getShippedAt() { return shippedAt; }
    public void setShippedAt(Instant shippedAt) { this.shippedAt = shippedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(Instant deliveredAt) { this.deliveredAt = deliveredAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }
}
