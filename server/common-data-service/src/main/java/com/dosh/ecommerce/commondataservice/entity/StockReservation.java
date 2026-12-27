package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Stock taken for one paid order. Keyed by the order reference so that a retried reserve or release call
 * from payment-service never changes stock twice.
 */
@Entity
@Table(name = "catalog_stock_reservation")
public class StockReservation {

    public enum Status { RESERVED, RELEASED }

    @Embeddable
    public static class Line {
        private Long productId;
        /** The colour/size taken from, or null for a product without variants. */
        private Long variantId;
        private int quantity;

        protected Line() {
        }

        public Line(Long productId, Long variantId, int quantity) {
            this.productId = productId;
            this.variantId = variantId;
            this.quantity = quantity;
        }

        public Long getProductId() { return productId; }
        public Long getVariantId() { return variantId; }
        public int getQuantity() { return quantity; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String orderRef;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "catalog_stock_reservation_line", joinColumns = @JoinColumn(name = "reservation_id"))
    private List<Line> lines = new ArrayList<>();

    private Instant createdAt;

    private Instant releasedAt;

    protected StockReservation() {
    }

    public StockReservation(String orderRef, List<Line> lines) {
        this.orderRef = orderRef;
        this.lines.addAll(lines);
        this.status = Status.RESERVED;
        this.createdAt = Instant.now();
    }

    public void markReleased() {
        this.status = Status.RELEASED;
        this.releasedAt = Instant.now();
    }

    public String getOrderRef() { return orderRef; }
    public Status getStatus() { return status; }
    public List<Line> getLines() { return lines; }
}
