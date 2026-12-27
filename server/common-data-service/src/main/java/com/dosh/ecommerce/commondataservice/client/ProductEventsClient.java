package com.dosh.ecommerce.commondataservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/** Tells the services that keep data about products (reviews, saved items) that a product was deleted. */
@Component
public class ProductEventsClient {

    private static final Logger log = LoggerFactory.getLogger(ProductEventsClient.class);

    private final RestClient reviews;
    private final RestClient wishlist;
    private final String internalKey;

    public ProductEventsClient(@Value("${review.base-url}") String reviewUrl,
                               @Value("${wishlist.base-url}") String wishlistUrl,
                               @Value("${security.internal-api-key:}") String internalKey) {
        this.reviews = client(reviewUrl);
        this.wishlist = client(wishlistUrl);
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    private static RestClient client(String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
    }

    /** True once review-service has dropped the product's reviews. */
    public boolean clearReviews(Long productId) {
        return send(reviews, "review-service", productId);
    }

    /** True once wishlist-service has dropped the product from every customer's saved items. */
    public boolean clearSavedItems(Long productId) {
        return send(wishlist, "wishlist-service", productId);
    }

    private boolean send(RestClient rest, String service, Long productId) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.delete().uri("/internal/products/{id}", productId).header("X-Internal-Api-Key", internalKey)
                    .retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not tell {} that product {} was deleted (will retry): {}", service, productId, e.getMessage());
            return false;
        }
    }
}
