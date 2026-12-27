package com.dosh.ecommerce.reviewservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.dosh.ecommerce.reviewservice.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Reads products from the catalog service, which owns them, and sends it each product's rating. */
@Component
public class CatalogClient {

    private static final Logger log = LoggerFactory.getLogger(CatalogClient.class);

    /** rating: average of visible reviews (null without reviews). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CatalogProduct(Long id, String name, BigDecimal price, String imageUrl, String brand, int stock,
                                 boolean active, BigDecimal rating, int reviewCount) {
    }

    /** average is null when the product has no visible reviews. */
    public record RatingUpdate(BigDecimal average, int count) {
    }

    private final RestClient rest;
    private final String internalKey;

    public CatalogClient(@Value("${catalog.base-url}") String baseUrl,
                         @Value("${security.internal-api-key:}") String internalKey) {
        this.internalKey = internalKey == null ? "" : internalKey.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(8));
        this.rest = RestClient.builder().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
    }

    /** Products keyed by id, in the order asked; ids unknown to the catalog are absent. */
    public Map<Long, CatalogProduct> lookup(Collection<Long> ids) {
        Map<Long, CatalogProduct> result = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        String idList = ids.stream().distinct().map(String::valueOf).collect(Collectors.joining(","));
        try {
            List<CatalogProduct> body = rest.get().uri("/products/lookup?ids={ids}", idList).retrieve()
                    .body(new ParameterizedTypeReference<List<CatalogProduct>>() {
                    });
            Map<Long, CatalogProduct> byId = new LinkedHashMap<>();
            if (body != null) {
                body.forEach(p -> byId.put(p.id(), p));
            }
            ids.forEach(id -> {
                if (byId.containsKey(id)) {
                    result.put(id, byId.get(id));
                }
            });
            return result;
        } catch (RestClientException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The product catalog is unavailable, try again shortly.");
        }
    }

    /** Gives the catalog a product's visible rating. False when the catalog could not be reached. */
    public boolean sendRating(Long productId, BigDecimal average, int count) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.put().uri("/internal/products/{id}/rating", productId).header("X-Internal-Api-Key", internalKey)
                    .body(new RatingUpdate(average, count)).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not send the rating of product {} to the catalog (will retry): {}", productId, e.getMessage());
            return false;
        }
    }
}
