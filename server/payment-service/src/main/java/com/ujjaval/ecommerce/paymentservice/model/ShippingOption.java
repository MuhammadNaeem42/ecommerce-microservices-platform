package com.ujjaval.ecommerce.paymentservice.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Delivery options offered at checkout. The prices here are the source of truth: the client only sends the
 * option key, never the price. Keep labels in sync with client/src/components/routes/checkout/shippingOptions.js.
 */
public enum ShippingOption {
    FREE("Everyday Free Shipping", 0),
    PREMIUM("Premium", 1000),
    EXPRESS("Express", 1500);

    private final String label;
    private final long chargeCents;

    ShippingOption(String label, long chargeCents) {
        this.label = label;
        this.chargeCents = chargeCents;
    }

    public String getLabel() {
        return label;
    }

    public long getChargeCents() {
        return chargeCents;
    }

    public static Optional<ShippingOption> fromKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String normalized = key.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(o -> o.name().equals(normalized)).findFirst();
    }
}
