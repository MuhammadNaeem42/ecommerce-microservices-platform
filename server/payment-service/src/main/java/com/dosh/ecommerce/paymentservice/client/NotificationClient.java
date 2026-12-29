package com.dosh.ecommerce.paymentservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.Duration;
import java.util.List;

/** Asks notification-service to email the customer about their order. */
@Component
public class NotificationClient {

    private static final Logger log = LoggerFactory.getLogger(NotificationClient.class);

    public record OrderEmail(String key, String to, String event, OrderDetails order) {
    }

    public record OrderDetails(Long orderId, String firstName, String lastName, boolean signedIn, String paymentMethod,
                               List<Item> items, BigDecimal subtotal, String discountCode, BigDecimal discount,
                               String deliveryType, BigDecimal deliveryCharge, BigDecimal paymentFee, BigDecimal total,
                               BigDecimal refunded, String currency, Address address, String carrier,
                               String trackingNumber, String cancelReason, Instant returnBy) {
    }

    public record Item(String name, String brand, String option, int quantity, BigDecimal unitPrice,
                       BigDecimal lineTotal) {
    }

    public record Address(String line1, String line2, String city, String state, String zip) {
    }

    /** event: APPROVED, REJECTED or REFUNDED. */
    public record ReturnEmail(String key, String to, String event, ReturnDetails details) {
    }

    public record ReturnDetails(Long returnId, Long orderId, String firstName, List<ReturnItem> items, String storeNote,
                                BigDecimal refund, String currency, String paymentMethod) {
    }

    public record ReturnItem(String name, String brand, String option, int quantity) {
    }

    private final RestClient rest;
    private final String internalKey;

    public NotificationClient(RestClient.Builder builder, @Value("${notification.base-url}") String baseUrl,
                              @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.rest = builder.clone().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    /** False if notification-service could not take the email; ReturnService asks again later. */
    public boolean returnEmail(ReturnEmail email) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.post().uri("/internal/emails/return").header("X-Internal-Api-Key", internalKey)
                    .body(email).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not hand email {} to notification-service (will retry): {}", email.key(), e.getMessage());
            return false;
        }
    }

    /** False if notification-service could not take the email; OrderEvents asks again later. */
    public boolean orderEmail(OrderEmail email) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.post().uri("/internal/emails/order").header("X-Internal-Api-Key", internalKey)
                    .body(email).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not hand email {} to notification-service (will retry): {}", email.key(), e.getMessage());
            return false;
        }
    }
}
