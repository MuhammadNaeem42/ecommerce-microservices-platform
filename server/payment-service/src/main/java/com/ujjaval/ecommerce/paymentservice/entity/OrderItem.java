package com.ujjaval.ecommerce.paymentservice.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.persistence.*;

/**
 * A line of an order. Name, brand and price are copied from the catalog at the time of purchase so the
 * order keeps its history even if the catalog changes later.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "customer_order_item")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private CustomerOrder order;

    private int productId;

    private String productName;

    private String brand;

    @Column(length = 512)
    private String imageURL;

    private long unitPriceCents;

    private int quantity;

    public long getLineTotalCents() {
        return unitPriceCents * quantity;
    }
}
