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
                               String trackingNumber, String cancelReason, Instant returnBy, PackageDetails pkg) {
    }

    /** soldBy: the shop sending it, null for the store's own items. */
    public record Item(String name, String brand, String option, int quantity, BigDecimal unitPrice,
                       BigDecimal lineTotal, String soldBy) {
    }

    /**
     * One package of an order sent in several (PACKAGE_SHIPPED, PACKAGE_REJECTED). seller: the shop sending it, null
     * for the store. refunded: what a rejected package gave back. cashDue: what the customer pays its courier.
     */
    public record PackageDetails(int number, int count, String seller, List<Item> items, String carrier,
                                 String trackingNumber, String rejectReason, BigDecimal refunded, BigDecimal cashDue) {
    }

    /**
     * To a marketplace seller about their part of an order. event: NEW_ORDER or CANCELLED. reference: "16-2".
     * cashToCollect: for cash on delivery, what the courier collects for this package.
     */
    public record SellerOrderEmail(String key, String to, String event, String shopName, Long orderId, Long subOrderId,
                                   String reference, List<Item> items, BigDecimal itemsTotal, String currency,
                                   String paymentMethod, BigDecimal cashToCollect, String deliveryType, String city,
                                   String note) {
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
    public boolean sellerOrderEmail(SellerOrderEmail email) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.post().uri("/internal/emails/seller-order").header("X-Internal-Api-Key", internalKey)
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
