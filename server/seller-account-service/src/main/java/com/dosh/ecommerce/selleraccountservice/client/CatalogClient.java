package com.dosh.ecommerce.selleraccountservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/** Tells the catalog about a shop: whose it is, its name and address, and whether its products may be sold. */
@Component
public class CatalogClient {

    private static final Logger log = LoggerFactory.getLogger(CatalogClient.class);

    /** active: approved (not suspended). onHoliday: its products are hidden until the seller is back. */
    public record SellerUpdate(String ownerUsername, String name, String slug, boolean active, boolean onHoliday,
                               boolean verified) {
    }

    private final RestClient rest;
    private final String internalKey;

    public CatalogClient(@Value("${catalog.base-url}") String baseUrl,
                         @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.rest = RestClient.builder().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    /** True once the catalog has it; false to try again later. Sending the same state twice is harmless. */
    public boolean updateSeller(Long id, SellerUpdate update) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.put().uri("/internal/sellers/{id}", id).header("X-Internal-Api-Key", internalKey)
                    .body(update).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not tell the catalog about shop {} (will retry): {}", id, e.getMessage());
            return false;
        }
    }
}
