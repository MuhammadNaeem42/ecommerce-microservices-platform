package com.dosh.ecommerce.commondataservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

/** Hands emails to notification-service, which keeps and sends them. */
@Component
public class NotificationClient {

    private static final Logger log = LoggerFactory.getLogger(NotificationClient.class);

    /** option: the colour/size, e.g. "Black, M"; null for any. */
    public record StockProduct(Long productId, String name, String brand, String option, BigDecimal price) {
    }

    /** key: the same key twice sends one email, so a retry after a lost answer is harmless. */
    public record BackInStockEmail(String key, String to, StockProduct product) {
    }

    /** option: the colour/size; null for a product sold as one item. */
    public record LowStockItem(Long productId, String name, String option, int stock) {
    }

    /** For the store's staff: items that just dropped to the threshold or below. */
    public record LowStockEmail(String key, String to, int threshold, List<LowStockItem> items, int alreadyLow) {
    }

    private final RestClient rest;
    private final String internalKey;

    public NotificationClient(@Value("${notification.base-url}") String baseUrl,
                              @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.rest = RestClient.builder().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    /** True once notification-service has the email; false to try again later. */
    public boolean backInStock(BackInStockEmail email) {
        return post("/internal/emails/back-in-stock", email.key(), email);
    }

    /** True once notification-service has the email; false to try again later. */
    public boolean lowStock(LowStockEmail email) {
        return post("/internal/emails/low-stock", email.key(), email);
    }

    private boolean post(String path, String key, Object email) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.post().uri(path).header("X-Internal-Api-Key", internalKey).body(email).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not hand email {} to notification-service (will retry): {}", key, e.getMessage());
            return false;
        }
    }
}
