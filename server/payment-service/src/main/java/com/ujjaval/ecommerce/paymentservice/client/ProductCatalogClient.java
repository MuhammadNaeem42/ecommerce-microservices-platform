package com.ujjaval.ecommerce.paymentservice.client;

import com.ujjaval.ecommerce.paymentservice.dto.CatalogProduct;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Reads authoritative product prices from common-data-service. */
@Component
public class ProductCatalogClient {

    private static final ParameterizedTypeReference<Map<String, CatalogProduct>> RESPONSE_TYPE =
            new ParameterizedTypeReference<Map<String, CatalogProduct>>() {
            };

    private final RestTemplate restTemplate;
    private final String baseUrl;

    public ProductCatalogClient(RestTemplateBuilder builder,
                                @Value("${catalog.base-url}") String baseUrl) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(5))
                .setReadTimeout(Duration.ofSeconds(10))
                .build();
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /** Returns the products keyed by id. Ids that do not exist in the catalog are absent from the map. */
    public Map<Integer, CatalogProduct> findByIds(Collection<Integer> ids) {
        String idList = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        Map<String, CatalogProduct> body;
        try {
            body = restTemplate.exchange(baseUrl + "/products?product_id={ids}", HttpMethod.GET, null,
                    RESPONSE_TYPE, idList).getBody();
        } catch (RestClientException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Product catalog is unavailable, try again shortly.", e);
        }

        Map<Integer, CatalogProduct> result = new HashMap<>();
        if (body != null) {
            body.values().forEach(p -> result.put(p.getId(), p));
        }
        return result;
    }
}
