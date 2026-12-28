package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Items a customer sent back that went back into stock. Keyed by the return's reference, so a retried
 * restock call from payment-service never adds stock twice.
 */
@Entity
@Table(name = "catalog_stock_return", indexes = @Index(name = "idx_stock_return_order", columnList = "order_ref"))
public class StockReturn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "return_ref", nullable = false, unique = true, length = 64)
    private String returnRef;

    /** The order whose reservation the items came from. */
    @Column(name = "order_ref", nullable = false, length = 64)
    private String orderRef;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "catalog_stock_return_line", joinColumns = @JoinColumn(name = "stock_return_id"))
    private List<StockReservation.Line> lines = new ArrayList<>();

    private Instant createdAt;

    protected StockReturn() {
    }

    public StockReturn(String returnRef, String orderRef, List<StockReservation.Line> lines) {
        this.returnRef = returnRef;
        this.orderRef = orderRef;
        this.lines.addAll(lines);
        this.createdAt = Instant.now();
    }

    public String getReturnRef() { return returnRef; }
    public String getOrderRef() { return orderRef; }
    public List<StockReservation.Line> getLines() { return lines; }
}
