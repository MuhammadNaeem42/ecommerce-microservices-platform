package com.ujjaval.ecommerce.paymentservice.entity;

public enum PaymentMethod {
    /** Paid up front through Stripe. */
    CARD,
    /** Paid in cash to the courier; the admin records the payment once the cash is in. */
    CASH_ON_DELIVERY
}
