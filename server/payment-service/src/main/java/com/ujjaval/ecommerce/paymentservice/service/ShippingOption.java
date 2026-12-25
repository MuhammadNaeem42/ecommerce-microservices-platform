package com.ujjaval.ecommerce.paymentservice.service;

import java.util.Arrays;
import java.util.Optional;

/** Delivery choices offered at checkout and what they cost. */
public enum ShippingOption {
    STANDARD("Standard delivery (5-7 business days)", 0),
    PREMIUM("Premium delivery (2-3 business days)", 1000),
    EXPRESS("Express delivery (next business day)", 1500);

    private final String label;
    private final long chargeCents;

    ShippingOption(String label, long chargeCents) {
        this.label = label;
        this.chargeCents = chargeCents;
    }

    public String label() { return label; }
    public long chargeCents() { return chargeCents; }

    public static Optional<ShippingOption> fromId(String id) {
        return Arrays.stream(values()).filter(o -> o.name().equalsIgnoreCase(id)).findFirst();
    }
}
