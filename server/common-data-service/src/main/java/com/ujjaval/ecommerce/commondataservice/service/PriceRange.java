package com.ujjaval.ecommerce.commondataservice.service;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Optional;

/** Price filter buckets. Lower bound inclusive, upper bound exclusive. */
public enum PriceRange {
    UNDER_50("0-50", "Under $50", null, 50),
    FROM_50_TO_100("50-100", "$50 to $100", 50, 100),
    FROM_100_TO_200("100-200", "$100 to $200", 100, 200),
    FROM_200_TO_400("200-400", "$200 to $400", 200, 400),
    OVER_400("400+", "$400 and above", 400, null);

    private final String id;
    private final String label;
    private final BigDecimal min;
    private final BigDecimal max;

    PriceRange(String id, String label, Integer min, Integer max) {
        this.id = id;
        this.label = label;
        this.min = min == null ? null : BigDecimal.valueOf(min);
        this.max = max == null ? null : BigDecimal.valueOf(max);
    }

    public String id() { return id; }
    public String label() { return label; }
    public BigDecimal min() { return min; }
    public BigDecimal max() { return max; }

    public static Optional<PriceRange> fromId(String id) {
        return Arrays.stream(values()).filter(r -> r.id.equals(id)).findFirst();
    }
}
