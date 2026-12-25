package com.ujjaval.ecommerce.paymentservice.entity;

public enum OrderStatus {
    /** Order is priced and a Stripe PaymentIntent exists, but the card has not been charged yet. */
    PENDING_PAYMENT,
    /** Stripe reported the PaymentIntent as succeeded. */
    PAID,
    /** The card was declined, the PaymentIntent was cancelled, or Stripe could not be reached. */
    PAYMENT_FAILED
}
