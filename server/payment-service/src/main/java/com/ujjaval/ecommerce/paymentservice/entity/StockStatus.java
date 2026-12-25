package com.ujjaval.ecommerce.paymentservice.entity;

/** Whether the order's items have been taken from catalog stock. */
public enum StockStatus {
    /** Not paid yet, or paid and waiting for the catalog to confirm (retried automatically). */
    NOT_RESERVED,
    RESERVED,
    /** Returned to stock because the order was cancelled. */
    RELEASED,
    /** Paid, but an item had sold out; the order was cancelled and refunded. */
    SHORTAGE
}
