package com.dosh.ecommerce.notificationservice.entity;

public enum EmailKind {
    ORDER_PLACED, ORDER_SHIPPED, ORDER_CANCELLED, PASSWORD_RESET, RETURN_APPROVED, RETURN_REJECTED, RETURN_REFUNDED, BACK_IN_STOCK,
    ORDER_DELIVERED, LOW_STOCK,
    /** Marketplace shops: a new application (to the store's admins), then the decisions (to the seller). */
    SELLER_APPLIED, SELLER_APPROVED, SELLER_REJECTED, SELLER_SUSPENDED, SELLER_REINSTATED,
    SELLER_VERIFICATION_SUBMITTED, SELLER_VERIFIED, SELLER_VERIFICATION_REJECTED,
    /** Orders split between sellers: to the customer about one package, and to a seller about their part. */
    ORDER_PACKAGE_SHIPPED, ORDER_PACKAGE_REJECTED, SELLER_NEW_ORDER, SELLER_ORDER_CANCELLED,
    PAYOUT_REQUESTED, PAYOUT_PAID, PAYOUT_REJECTED
}
