package com.dosh.ecommerce.financeservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Currency;
import java.util.Locale;

/** Amounts are kept in cents. */
public final class Money {

    private Money() {
    }

    public static BigDecimal fromCents(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    public static long toCents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    /** rateBp is in basis points: 1000 is 10%. Rounded half up to the cent. */
    public static long percentOf(long cents, int rateBp) {
        return Math.floorDiv(Math.multiplyExact(cents, rateBp) + 5_000, 10_000);
    }

    /** 1250 basis points: 12.5 (percent). */
    public static BigDecimal percent(Integer rateBp) {
        if (rateBp == null) {
            return null;
        }
        BigDecimal p = BigDecimal.valueOf(rateBp, 2).stripTrailingZeros();
        return p.scale() < 0 ? p.setScale(0) : p;
    }

    public static int basisPoints(BigDecimal percent) {
        return percent.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).intValueExact();
    }

    /** "$12.50", in the store's currency. */
    public static String format(long cents, String currency) {
        NumberFormat f = NumberFormat.getCurrencyInstance(Locale.US);
        try {
            f.setCurrency(Currency.getInstance(currency.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException | NullPointerException e) {
            // unknown code: dollar sign
        }
        return f.format(fromCents(cents));
    }
}
