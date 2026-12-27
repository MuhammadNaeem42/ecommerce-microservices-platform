package com.ujjaval.ecommerce.commondataservice.service;

import org.springframework.data.domain.Sort;

import java.util.Arrays;

public enum SortOption {
    NEWEST("newest", "Newest", Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))),
    POPULAR("popular", "Best selling", Sort.by(Sort.Order.desc("soldCount"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"))),
    PRICE_ASC("price_asc", "Price: low to high", Sort.by(Sort.Order.asc("price"), Sort.Order.desc("id"))),
    PRICE_DESC("price_desc", "Price: high to low", Sort.by(Sort.Order.desc("price"), Sort.Order.desc("id"))),
    // unrated products (null average) sort last in MySQL and H2
    TOP_RATED("top_rated", "Top rated", Sort.by(Sort.Order.desc("ratingAverage"), Sort.Order.desc("ratingCount"),
            Sort.Order.desc("soldCount"), Sort.Order.desc("id")));

    private final String id;
    private final String label;
    private final Sort sort;

    SortOption(String id, String label, Sort sort) {
        this.id = id;
        this.label = label;
        this.sort = sort;
    }

    public String id() { return id; }
    public String label() { return label; }
    public Sort sort() { return sort; }

    public static SortOption fromId(String id) {
        return Arrays.stream(values()).filter(s -> s.id.equals(id)).findFirst().orElse(NEWEST);
    }
}
