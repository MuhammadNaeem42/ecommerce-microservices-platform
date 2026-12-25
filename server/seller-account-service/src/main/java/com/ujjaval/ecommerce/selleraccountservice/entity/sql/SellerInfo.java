package com.ujjaval.ecommerce.selleraccountservice.entity.sql;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import jakarta.persistence.*;
import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@ToString
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = "username"))
public class SellerInfo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    /** Owner of the seller account: the username from authentication-service. */
    @Column(nullable = false)
    private String username;

    @Column(nullable = false)
    private String companyName;

    private double balance;

    /** Average of all review ratings, 0 when there are no reviews. */
    private float rating;

    private int reviewCount;

    private boolean verificationStatus;

    /** 0 = individual, 1 = business. */
    private int accountType;

    private Instant lastLoginTime;

    private int totalActiveOrders;

    private int totalCancelledOrders;

    private int totalDeliveredOrders;

    private int totalOrders;

    @Column(nullable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }
}
