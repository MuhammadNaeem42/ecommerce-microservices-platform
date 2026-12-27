package com.ujjaval.ecommerce.commondataservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/** Asks payment-service whether a customer has received a product (to allow a review). */
@Component
public class PurchaseClient {

    public enum Answer { YES, NO, UNKNOWN }

    record PurchaseCheck(boolean received) {
    }

    private static final Logger log = LoggerFactory.getLogger(PurchaseClient.class);

    private final RestClient rest;
    private final String internalKey;

    public PurchaseClient(@Value("${payment.base-url}") String baseUrl,
                          @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.rest = RestClient.builder().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    public Answer hasReceived(String username, Long productId) {
        if (internalKey.isEmpty()) {
            return Answer.UNKNOWN;
        }
        try {
            PurchaseCheck check = rest.get()
                    .uri("/internal/purchases/check?username={u}&productId={p}", username, productId)
                    .header("X-Internal-Api-Key", internalKey).retrieve().body(PurchaseCheck.class);
            return check != null && check.received() ? Answer.YES : Answer.NO;
        } catch (RestClientException e) {
            log.warn("Could not check purchases with payment-service: {}", e.getMessage());
            return Answer.UNKNOWN;
        }
    }
}
