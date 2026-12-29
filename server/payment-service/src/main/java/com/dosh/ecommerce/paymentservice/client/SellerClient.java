package com.dosh.ecommerce.paymentservice.client;

import com.dosh.ecommerce.paymentservice.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.Optional;

/** Asks seller-account-service who runs a shop and where to email it. */
@Component
public class SellerClient {

    private static final Logger log = LoggerFactory.getLogger(SellerClient.class);

    /** status: PENDING, APPROVED, REJECTED or SUSPENDED. */
    public record Shop(Long id, String name, String slug, String status, String ownerUsername, String contactEmail) {
        /** Approved shops, and suspended ones: they still send what was ordered before. */
        public boolean mayFulfil() {
            return "APPROVED".equals(status) || "SUSPENDED".equals(status);
        }
    }

    private final RestClient rest;
    private final String internalKey;

    public SellerClient(RestClient.Builder builder, @Value("${sellers.base-url}") String baseUrl,
                        @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.rest = builder.clone().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    /** The shop this user runs, if any. Throws 502 if seller-account-service can't be reached. */
    public Optional<Shop> byOwner(String username) {
        try {
            return Optional.ofNullable(rest.get().uri("/internal/sellers/by-owner/{username}", username)
                    .header("X-Internal-Api-Key", internalKey).retrieve().body(Shop.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            log.warn("Could not look up the shop of {}: {}", username, e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Your shop's details can't be loaded right now. Try again shortly.");
        }
    }

    public enum Found { FOUND, GONE, UNAVAILABLE }

    public record Lookup(Found found, Shop shop) {
    }

    /** A shop by id, for emails: GONE if it no longer exists, UNAVAILABLE if the service could not be reached. */
    public Lookup byId(Long id) {
        if (internalKey.isEmpty()) {
            return new Lookup(Found.UNAVAILABLE, null);
        }
        try {
            Shop shop = rest.get().uri("/internal/sellers/{id}", id).header("X-Internal-Api-Key", internalKey)
                    .retrieve().body(Shop.class);
            return shop == null ? new Lookup(Found.GONE, null) : new Lookup(Found.FOUND, shop);
        } catch (HttpClientErrorException.NotFound e) {
            return new Lookup(Found.GONE, null);
        } catch (RestClientException e) {
            log.warn("Could not look up shop {} (will retry): {}", id, e.getMessage());
            return new Lookup(Found.UNAVAILABLE, null);
        }
    }
}
