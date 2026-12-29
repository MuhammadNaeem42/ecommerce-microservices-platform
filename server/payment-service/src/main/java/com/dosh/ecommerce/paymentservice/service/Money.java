package com.dosh.ecommerce.paymentservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {

    private Money() {
    }

    public static long toCents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    public static BigDecimal fromCents(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    /**
     * Shares amount out in proportion to weights, in whole cents that add up to it exactly (the cents left over by
     * rounding down go to the largest remainders, the earlier one first on a tie). All zero weights: the first takes
     * it all.
     */
    public static long[] split(long amount, long[] weights) {
        long[] shares = new long[weights.length];
        if (weights.length == 0) {
            return shares;
        }
        java.math.BigInteger total = java.math.BigInteger.ZERO;
        for (long w : weights) {
            total = total.add(java.math.BigInteger.valueOf(Math.max(w, 0)));
        }
        if (total.signum() == 0) {
            shares[0] = amount;
            return shares;
        }
        java.math.BigInteger[] remainders = new java.math.BigInteger[weights.length];
        long given = 0;
        for (int i = 0; i < weights.length; i++) {
            java.math.BigInteger[] qr = java.math.BigInteger.valueOf(amount)
                    .multiply(java.math.BigInteger.valueOf(Math.max(weights[i], 0))).divideAndRemainder(total);
            shares[i] = qr[0].longValueExact();
            remainders[i] = qr[1];
            given += shares[i];
        }
        Integer[] order = new Integer[weights.length];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> remainders[b].compareTo(remainders[a]));
        for (int k = 0; given < amount; k = (k + 1) % order.length) {
            shares[order[k]]++;
            given++;
        }
        return shares;
    }
}
