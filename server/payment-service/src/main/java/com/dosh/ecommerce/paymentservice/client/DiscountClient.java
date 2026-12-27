package com.dosh.ecommerce.paymentservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
import java.util.Locale;
import java.util.Map;

/** Talks to discount-service, which owns discount codes and counts their uses. */
@Component
public class DiscountClient {

    private static final Logger log = LoggerFactory.getLogger(DiscountClient.class);
    static final String UNAVAILABLE = "Discount codes are unavailable right now. Remove the code or try again shortly.";

    /** What a code takes off an order, in cents. code is the code as the store spells it. */
    public record Quote(String code, String label, long discountCents) {
    }

    record QuoteRequest(String code, long subtotalCents, String email, String username) {
    }

    record RedeemRequest(String orderRef, String code, long subtotalCents, String email, String username,
                         boolean confirmed) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorBody(String error, Map<String, String> details) {
    }

    private final RestClient rest;
    private final String internalKey;

    public DiscountClient(RestClient.Builder builder, @Value("${discount.base-url}") String baseUrl,
                          @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.rest = builder.clone().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    /** The code as typed, trimmed and upper-cased, or null when none was given. */
    public static String normalize(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    /** Prices the code for a subtotal without using it. A refused code is a 422 with the reason. */
    public Quote quote(String code, long subtotalCents, String email, String username) {
        return call(() -> rest.post().uri("/internal/quote").header("X-Internal-Api-Key", internalKey)
                .body(new QuoteRequest(code, subtotalCents, email, username)).retrieve().body(Quote.class));
    }

    /**
     * Takes one use of the code for the order. It is held (and given back after a while if the order is never
     * paid) until {@link #confirm} or {@link #release}. Asking again for the same order returns the same answer.
     */
    public Quote redeem(String orderRef, String code, long subtotalCents, String email, String username) {
        return call(() -> rest.post().uri("/internal/redemptions").header("X-Internal-Api-Key", internalKey)
                .body(new RedeemRequest(orderRef, code, subtotalCents, email, username, false)).retrieve()
                .body(Quote.class));
    }

    /** The order was placed or paid: the use is kept. False when discount-service could not be reached. */
    public boolean confirm(String orderRef) {
        return send("/internal/redemptions/{ref}/confirm", orderRef);
    }

    /** The order was cancelled or dropped: the use goes back. False when discount-service could not be reached. */
    public boolean release(String orderRef) {
        return send("/internal/redemptions/{ref}/release", orderRef);
    }

    private boolean send(String path, String orderRef) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.post().uri(path, orderRef).header("X-Internal-Api-Key", internalKey).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not update the discount of {} (will retry): {}", orderRef, e.getMessage());
            return false;
        }
    }

    private Quote call(java.util.function.Supplier<Quote> request) {
        if (internalKey.isEmpty()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE);
        }
        try {
            Quote quote = request.get();
            if (quote == null) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE);
            }
            return quote;
        } catch (HttpClientErrorException e) {
            String reason = "This code is not valid.";
            if (e.getStatusCode().value() == 422) {
                try {
                    ErrorBody body = e.getResponseBodyAs(ErrorBody.class);
                    if (body != null && body.error() != null) {
                        reason = body.error();
                    }
                } catch (RuntimeException unreadable) {
                    // keep the generic reason
                }
            } else {
                log.warn("discount-service refused a request: {}", e.getMessage());
            }
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, reason, Map.of("discountCode", reason));
        } catch (RestClientException e) {
            log.warn("Could not reach discount-service: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE);
        }
    }
}
