package com.dosh.ecommerce.wishlistservice.dto;

import java.math.BigDecimal;

/** The same shape as the catalog's product cards, so the store renders saved items like any other product. */
public record ProductCard(Long id, String name, BigDecimal price, String imageUrl, String brand, int stock,
                          boolean inStock, BigDecimal rating, int reviewCount) {
}
