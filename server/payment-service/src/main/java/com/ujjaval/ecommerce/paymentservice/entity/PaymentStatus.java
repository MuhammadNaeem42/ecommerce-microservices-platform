package com.ujjaval.ecommerce.paymentservice.entity;

public enum PaymentStatus {
    PENDING_PAYMENT,
    PAID,
    PAYMENT_FAILED,
    PARTIALLY_REFUNDED,
    REFUNDED;

    /** Money was received for the order (some of it may have been refunded since). */
    public boolean isPaid() {
        return this == PAID || this == PARTIALLY_REFUNDED || this == REFUNDED;
    }
}
