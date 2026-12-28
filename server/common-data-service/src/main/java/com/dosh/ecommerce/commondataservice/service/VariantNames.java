package com.dosh.ecommerce.commondataservice.service;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Consistent spelling of sizes and colours, so "m", " M " and "M" are one size in filters, and sizes sort the
 * way shoppers expect (XS, S, M, L, then 28, 30, 32) instead of alphabetically.
 */
public final class VariantNames {

    static final List<String> LETTER_SIZES = List.of("XXS", "XS", "S", "M", "L", "XL", "XXL", "2XL", "XXXL", "3XL",
            "4XL", "5XL");
    static final String ONE_SIZE = "One size";

    private VariantNames() {
    }

    public static String size(String raw) {
        String s = clean(raw);
        if (s == null) {
            return null;
        }
        String upper = s.toUpperCase(Locale.ROOT);
        if (LETTER_SIZES.contains(upper)) {
            return upper;
        }
        if (upper.equals("ONE SIZE") || upper.equals("OS") || upper.equals("ONESIZE")) {
            return ONE_SIZE;
        }
        return s;
    }

    /** "navy BLUE" becomes "Navy blue". */
    public static String color(String raw) {
        String s = clean(raw);
        if (s == null) {
            return null;
        }
        String lower = s.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    /** Letter sizes in their usual order, then numeric sizes by value, then anything else alphabetically. */
    public static final Comparator<String> SIZE_ORDER = Comparator
            .comparingInt(VariantNames::sizeGroup)
            .thenComparingInt(s -> LETTER_SIZES.indexOf(s.toUpperCase(Locale.ROOT)))
            .thenComparing(VariantNames::leadingNumber, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(s -> s.toLowerCase(Locale.ROOT));

    private static int sizeGroup(String s) {
        if (LETTER_SIZES.contains(s.toUpperCase(Locale.ROOT))) {
            return 0;
        }
        if (leadingNumber(s) != null) {
            return 1;
        }
        return s.equals(ONE_SIZE) ? 3 : 2;
    }

    private static BigDecimal leadingNumber(String s) {
        var m = java.util.regex.Pattern.compile("^(\\d{1,4}(?:[.,]\\d{1,2})?)").matcher(s);
        return m.find() ? new BigDecimal(m.group(1).replace(',', '.')) : null;
    }

    private static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().replaceAll("\\s+", " ");
        return s.isEmpty() ? null : s;
    }
}
