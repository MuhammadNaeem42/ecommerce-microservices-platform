package com.dosh.ecommerce.paymentservice.entity;

/** REFUNDING: the refund is going through right now; WITHDRAWN: the customer took the request back. */
public enum ReturnStatus {
    REQUESTED, APPROVED, REJECTED, REFUNDING, REFUNDED, WITHDRAWN;

    /** Still in progress: no other return can be opened for the order meanwhile. */
    public boolean isOpen() {
        return this == REQUESTED || this == APPROVED || this == REFUNDING;
    }

    /** Its items count as returned (or on their way back). */
    public boolean holdsItems() {
        return isOpen() || this == REFUNDED;
    }
}
