package com.ujjaval.ecommerce.paymentservice.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "customer_order", indexes = {
        @Index(columnList = "paymentIntentId", unique = true),
        @Index(columnList = "username")
})
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private OrderStatus status;

    /** Username from the authentication-service JWT; null for guest checkout. */
    private String username;

    @Column(nullable = false)
    private String customerEmail;

    // Shipping address
    private String firstName;
    private String lastName;
    private String addressLine1;
    private String addressLine2;
    private String city;
    private String stateCode;
    private String zipCode;
    private String phoneNumber;

    @Column(nullable = false, length = 32)
    private String shippingOption;

    private String deliveryType;

    /** All amounts are stored in the smallest currency unit (cents). */
    private long subtotalCents;
    private long deliveryChargeCents;
    private long totalCents;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 64)
    private String paymentIntentId;
    private String chargeId;
    private String balanceTransactionId;
    @Column(length = 512)
    private String receiptUrl;
    private String cardBrand;
    private String cardLast4;
    private Long cardExpMonth;
    private Long cardExpYear;
    @Column(length = 512)
    private String failureReason;

    /** Optimistic lock: the browser's confirm call and a Stripe webhook may update the same order. */
    @Version
    private Long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("id ASC")
    private List<OrderItem> items = new ArrayList<>();

    @Column(nullable = false)
    private Instant createdAt;
    private Instant updatedAt;
    private Instant paidAt;

    public void addItem(OrderItem item) {
        item.setOrder(this);
        items.add(item);
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
