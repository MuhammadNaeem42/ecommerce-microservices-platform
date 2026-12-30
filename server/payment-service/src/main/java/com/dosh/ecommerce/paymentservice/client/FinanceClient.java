package com.dosh.ecommerce.paymentservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Tells finance-service what each marketplace shop earned from a package: what was sold and for how much, whether
 * it arrived, the cash the shop's courier collected and what was refunded since. finance-service works out the
 * commission and keeps the shop's balance; sending the same figures twice changes nothing.
 */
@Component
public class FinanceClient {

    private static final Logger log = LoggerFactory.getLogger(FinanceClient.class);

    /**
     * One shop's package. Amounts are in cents.
     *
     * @param itemsCents         the items at the shop's prices
     * @param discountCents      the package's share of the order's discount code (the store pays for those)
     * @param deliveryCents      the package's share of the delivery charge and cash on delivery fee
     * @param cashCollectedCents cash the shop's courier took from the customer (cash on delivery, once delivered)
     * @param settlesAt          when the return window of a delivered package ends (null if not delivered)
     * @param held               a return of one of its items is still open: the earnings wait for it
     */
    public record PackageEarnings(Long subOrderId, Long orderId, String reference, Long sellerId, String sellerName,
                                  String currency, String paymentMethod, String status, Instant placedAt,
                                  Instant deliveredAt, Instant settlesAt, boolean held, long itemsCents,
                                  long discountCents, long deliveryCents, long cashCollectedCents,
                                  List<Line> lines, List<Refund> refunds) {
    }

    public record Line(Long orderItemId, Long productId, String productName, String option, Long categoryId,
                       String categoryName, int quantity, long unitPriceCents, long lineTotalCents) {
    }

    /** A return refunded to the customer: amountCents is this package's share of it. */
    public record Refund(Long returnId, Instant refundedAt, long amountCents, List<RefundLine> lines) {
    }

    public record RefundLine(Long orderItemId, int quantity) {
    }

    private final RestClient rest;
    private final String internalKey;

    public FinanceClient(RestClient.Builder builder, @Value("${finance.base-url}") String baseUrl,
                         @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.rest = builder.clone().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
    }

    /** False if finance-service couldn't be reached or refused it: sent again on the next run. */
    public boolean packageEarnings(PackageEarnings earnings) {
        try {
            rest.put().uri("/internal/finance/packages/{id}", earnings.subOrderId())
                    .header("X-Internal-Api-Key", internalKey).contentType(MediaType.APPLICATION_JSON)
                    .body(earnings).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not send package {} to finance-service: {}", earnings.reference(), e.getMessage());
            return false;
        }
    }
}
