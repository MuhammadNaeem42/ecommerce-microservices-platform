package com.dosh.ecommerce.paymentservice.entity;

/**
 * Where one seller's part of an order is. NEW until the seller (or, for the store's own items, an admin) accepts it;
 * REJECTED when they can't send it (refunded, back in stock); CANCELLED when the whole order was cancelled.
 */
public enum SubOrderStatus {
    NEW, ACCEPTED, PACKED, SHIPPED, DELIVERED, REJECTED, CANCELLED;

    /** Still part of the order (it was neither rejected nor cancelled). */
    public boolean isLive() {
        return this != REJECTED && this != CANCELLED;
    }

    /** Not sent yet, so it can still be rejected. */
    public boolean isOpen() {
        return this == NEW || this == ACCEPTED || this == PACKED;
    }

    /** It has left the seller. */
    public boolean isSent() {
        return this == SHIPPED || this == DELIVERED;
    }
}
