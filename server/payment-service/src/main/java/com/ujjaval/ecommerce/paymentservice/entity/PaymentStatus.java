package com.ujjaval.ecommerce.paymentservice.entity;

public enum PaymentStatus {
    PENDING_PAYMENT,
    /** A cash on delivery order: confirmed and shippable, paid when the courier collects the cash. */
    CASH_DUE,
    PAID,
    PAYMENT_FAILED,
    PARTIALLY_REFUNDED,
    REFUNDED;

    /** Money was received for the order (some of it may have been refunded since). */
    public boolean isPaid() {
        return this == PAID || this == PARTIALLY_REFUNDED || this == REFUNDED;
    }

    /** A real order the store has to deliver: paid by card, or cash on delivery. */
    public boolean isConfirmed() {
        return isPaid() || this == CASH_DUE;
    }
}
