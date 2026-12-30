package com.dosh.ecommerce.paymentservice.client;

import com.dosh.ecommerce.paymentservice.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/** Talks to common-data-service: authoritative prices and stock. */
@Component
public class CatalogClient {

    private static final Logger log = LoggerFactory.getLogger(CatalogClient.class);

    /**
     * variants: the product's colours and sizes (empty when it is sold as one item). seller: the marketplace shop
     * selling it, null for the store's own products. category: where it is listed (commission can depend on it).
     */
    public record CatalogProduct(Long id, String name, BigDecimal price, String imageUrl, String brand, int stock,
                                 boolean active, List<CatalogVariant> variants, CatalogSeller seller,
                                 CatalogCategory category) {
        public CatalogProduct {
            variants = variants == null ? List.of() : List.copyOf(variants);
        }

        public CatalogProduct(Long id, String name, BigDecimal price, String imageUrl, String brand, int stock,
                              boolean active, List<CatalogVariant> variants, CatalogSeller seller) {
            this(id, name, price, imageUrl, brand, stock, active, variants, seller, null);
        }

        public CatalogProduct(Long id, String name, BigDecimal price, String imageUrl, String brand, int stock,
                              boolean active, List<CatalogVariant> variants) {
            this(id, name, price, imageUrl, brand, stock, active, variants, null);
        }

        public CatalogProduct(Long id, String name, BigDecimal price, String imageUrl, String brand, int stock,
                              boolean active) {
            this(id, name, price, imageUrl, brand, stock, active, List.of(), null);
        }

        public Optional<CatalogVariant> variant(Long variantId) {
            return variants.stream().filter(v -> v.id().equals(variantId)).findFirst();
        }
    }

    public record CatalogSeller(Long id, String name, String slug) {
    }

    public record CatalogCategory(Long id, String name) {
    }

    public record CatalogVariant(Long id, String color, String size, int stock) {
        /** "Black, M", "M" or "Black". */
        public String label() {
            return color == null ? size : size == null ? color : color + ", " + size;
        }
    }

    /** variantId: the colour/size, for products that have them. */
    public record StockLine(Long productId, Long variantId, int quantity) {
    }

    public enum ReserveOutcome { RESERVED, SHORTAGE, UNAVAILABLE }

    private final RestClient rest;
    private final String internalKey;

    public CatalogClient(RestClient.Builder builder, @Value("${catalog.base-url}") String baseUrl,
                         @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.rest = builder.baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
        if (this.internalKey.isEmpty()) {
            log.warn("INTERNAL_API_KEY is not set: paid orders cannot take stock from the catalog.");
        }
    }

    /** Products keyed by id; ids unknown to the catalog are absent. */
    public Map<Long, CatalogProduct> lookup(Collection<Long> ids) {
        String idList = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        try {
            List<CatalogProduct> body = rest.get().uri("/products/lookup?ids={ids}", idList).retrieve()
                    .body(new ParameterizedTypeReference<List<CatalogProduct>>() {
                    });
            Map<Long, CatalogProduct> result = new HashMap<>();
            if (body != null) {
                body.forEach(p -> result.put(p.id(), p));
            }
            return result;
        } catch (RestClientException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "The product catalog is unavailable, try again shortly.");
        }
    }

    /** Takes stock for a paid order (idempotent per order reference). */
    public ReserveOutcome reserve(String orderRef, List<StockLine> lines) {
        if (internalKey.isEmpty()) {
            return ReserveOutcome.UNAVAILABLE;
        }
        try {
            rest.post().uri("/internal/stock/reserve").header("X-Internal-Api-Key", internalKey)
                    .body(Map.of("orderRef", orderRef, "items", lines)).retrieve().toBodilessEntity();
            return ReserveOutcome.RESERVED;
        } catch (HttpClientErrorException.Conflict e) {
            log.warn("Stock shortage for {}: {}", orderRef, e.getResponseBodyAsString());
            return ReserveOutcome.SHORTAGE;
        } catch (RestClientException e) {
            log.warn("Could not reserve stock for {} (will retry): {}", orderRef, e.getMessage());
            return ReserveOutcome.UNAVAILABLE;
        }
    }

    public enum RestockOutcome { DONE, REFUSED, UNAVAILABLE }

    /** Puts returned items back in stock (idempotent per return). REFUSED: more than the order took. */
    public RestockOutcome restock(String returnRef, String orderRef, List<StockLine> lines) {
        if (internalKey.isEmpty()) {
            return RestockOutcome.UNAVAILABLE;
        }
        try {
            rest.post().uri("/internal/stock/restock").header("X-Internal-Api-Key", internalKey)
                    .body(Map.of("returnRef", returnRef, "orderRef", orderRef, "items", lines)).retrieve().toBodilessEntity();
            return RestockOutcome.DONE;
        } catch (HttpClientErrorException.Conflict e) {
            log.error("Catalog refused to restock {}: {}", returnRef, e.getResponseBodyAsString());
            return RestockOutcome.REFUSED;
        } catch (RestClientException e) {
            log.warn("Could not restock {} (will retry): {}", returnRef, e.getMessage());
            return RestockOutcome.UNAVAILABLE;
        }
    }

    /** Returns the order's stock (idempotent). Returns false if the catalog could not be reached. */
    public boolean release(String orderRef) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.post().uri("/internal/stock/release").header("X-Internal-Api-Key", internalKey)
                    .body(Map.of("orderRef", orderRef)).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not release stock for {}: {}", orderRef, e.getMessage());
            return false;
        }
    }
}
