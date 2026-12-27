package com.ujjaval.ecommerce.paymentservice.entity;

public enum DiscountType {
    /** value is a percentage of the subtotal (1 to 100). */
    PERCENT,
    /** value is an amount in the store currency, taken off the subtotal. */
    FIXED
}
