package com.ujjaval.ecommerce.commondataservice.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

final class Slugs {

    private Slugs() {
    }

    /** "Home & Living" -> "home-living"; appends -2, -3... while the slug is taken. */
    static String unique(String name, Predicate<String> taken) {
        String base = Normalizer.normalize(name, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (base.isEmpty()) {
            base = "item";
        }
        if (base.length() > 90) {
            base = base.substring(0, 90);
        }
        String candidate = base;
        int n = 2;
        while (taken.test(candidate)) {
            candidate = base + "-" + n++;
        }
        return candidate;
    }
}
