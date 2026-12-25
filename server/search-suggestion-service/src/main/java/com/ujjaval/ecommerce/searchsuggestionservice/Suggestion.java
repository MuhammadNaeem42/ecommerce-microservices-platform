package com.ujjaval.ecommerce.searchsuggestionservice;

/**
 * One suggestion. "query" is the storefront filter to open, e.g. "department=women&category=dresses",
 * ready to append to /products?.
 */
public record Suggestion(String label, String kind, String query) {
}
