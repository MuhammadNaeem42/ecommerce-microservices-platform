package com.dosh.ecommerce.wishlistservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.dosh.ecommerce.wishlistservice.exception.ApiException;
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

/** Reads products from the catalog service, which owns them. */
@Component
public class CatalogClient {

    /** rating: average of visible reviews (null without reviews). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CatalogProduct(Long id, String name, BigDecimal price, String imageUrl, String brand, int stock,
                                 boolean active, BigDecimal rating, int reviewCount) {
    }

    private final RestClient rest;

    public CatalogClient(@Value("${catalog.base-url}") String baseUrl) {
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
}
