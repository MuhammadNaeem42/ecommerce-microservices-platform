package com.dosh.ecommerce.discountservice.entity;

public enum RedemptionStatus {
    /** A card checkout is being paid: the use is held until holdUntil. */
    HELD,
    /** The order was placed (paid, or cash on delivery). */
    CONFIRMED,
    /** The order was cancelled or never went through: the use is given back. */
    RELEASED
}
