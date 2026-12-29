package com.dosh.ecommerce.selleraccountservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/** Hands emails about shops to notification-service, which keeps and sends them. */
@Component
public class NotificationClient {

    private static final Logger log = LoggerFactory.getLogger(NotificationClient.class);

    /**
     * event: APPLIED (to the store's admins), APPROVED, REJECTED, SUSPENDED or REINSTATED (to the seller).
     * key: the same key twice sends one email.
     */
    public record SellerEmail(String key, String to, String event, Long shopId, String shopName, String shopSlug,
                              String ownerUsername, String note) {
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
    public boolean sellerEmail(SellerEmail email) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.post().uri("/internal/emails/seller").header("X-Internal-Api-Key", internalKey)
                    .body(email).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not hand email {} to notification-service (will retry): {}", email.key(), e.getMessage());
            return false;
        }
    }
}
