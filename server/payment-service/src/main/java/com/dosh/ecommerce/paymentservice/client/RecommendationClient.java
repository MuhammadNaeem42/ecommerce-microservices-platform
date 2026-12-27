package com.dosh.ecommerce.paymentservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Feeds recommendation-service ("customers also bought"). Only the order reference, product ids and the date
 * leave this service: never who ordered or what they paid.
 */
@Component
public class RecommendationClient {

    private static final Logger log = LoggerFactory.getLogger(RecommendationClient.class);

    record PlacedOrder(List<Long> productIds, Instant placedAt) {
    }

    private final RestClient rest;
    private final String internalKey;

    public RecommendationClient(RestClient.Builder builder, @Value("${recommendation.base-url}") String baseUrl,
                                @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.rest = builder.clone().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    /** The order was placed: its products count as bought together. */
    public boolean orderPlaced(String orderRef, List<Long> productIds, Instant placedAt) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.put().uri("/internal/purchases/{ref}", orderRef).header("X-Internal-Api-Key", internalKey)
                    .body(new PlacedOrder(productIds, placedAt)).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not send order {} to recommendation-service (will retry): {}", orderRef, e.getMessage());
            return false;
        }
    }

    /** The order was cancelled or fully refunded: it no longer counts. */
    public boolean orderWithdrawn(String orderRef) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.delete().uri("/internal/purchases/{ref}", orderRef).header("X-Internal-Api-Key", internalKey)
                    .retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not withdraw order {} from recommendation-service (will retry): {}", orderRef, e.getMessage());
            return false;
        }
    }
}
