package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.client.DiscountClient;
import com.dosh.ecommerce.paymentservice.client.RecommendationClient;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.OrderItem;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Tells discount-service and recommendation-service what happened to orders (a transactional outbox).
 * Every change to an order marks it pending in the same transaction; this job then works out what the other
 * services should know, sends only what changed, and clears the mark. A service that is down is simply asked
 * again on the next run, so nothing is lost and nothing is sent twice in a way that matters.
 */
@Service
public class OrderEvents {

    /** Orders that count as bought together. */
    static final Set<PaymentStatus> PLACED = EnumSet.of(PaymentStatus.CASH_DUE, PaymentStatus.PAID,
            PaymentStatus.PARTIALLY_REFUNDED);
    /** Orders whose discount use is kept: placed or paid, even if refunded later. */
    static final Set<PaymentStatus> DISCOUNT_KEPT = EnumSet.of(PaymentStatus.CASH_DUE, PaymentStatus.PAID,
            PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);

    public static final String INCLUDED = "INCLUDED";
    public static final String EXCLUDED = "EXCLUDED";
    public static final String HELD = "HELD";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String RELEASED = "RELEASED";

    private final CustomerOrderRepository orders;
    private final DiscountClient discounts;
    private final RecommendationClient recommendations;

    public OrderEvents(CustomerOrderRepository orders, DiscountClient discounts,
                       RecommendationClient recommendations) {
        this.orders = orders;
        this.discounts = discounts;
        this.recommendations = recommendations;
    }

    @Scheduled(fixedDelayString = "${order-events.interval-ms:10000}", initialDelay = 15000)
    public void publishPending() {
        orders.findWithPendingEvents(PageRequest.of(0, 100)).forEach(this::publish);
    }

    void publish(CustomerOrder order) {
        String ref = order.stockReference();
        boolean done = true;

        String reco = order.getPublishedRecoState();
        String wantedReco = PLACED.contains(order.getPaymentStatus())
                && order.getFulfillmentStatus() != FulfillmentStatus.CANCELLED ? INCLUDED : EXCLUDED;
        if (!Objects.equals(reco, wantedReco)) {
            boolean sent;
            if (INCLUDED.equals(wantedReco)) {
                List<Long> products = order.getItems().stream().map(OrderItem::getProductId).distinct().toList();
                Instant placedAt = order.getPaidAt() != null ? order.getPaidAt() : order.getCreatedAt();
                sent = recommendations.orderPlaced(ref, products, placedAt);
            } else {
                // never sent: nothing to take back
                sent = reco == null || recommendations.orderWithdrawn(ref);
            }
            if (sent) {
                reco = wantedReco;
            } else {
                done = false;
            }
        }

        String discount = order.getPublishedDiscountState();
        if (order.getDiscountCode() != null) {
            String wanted = order.getFulfillmentStatus() == FulfillmentStatus.CANCELLED ? RELEASED
                    : DISCOUNT_KEPT.contains(order.getPaymentStatus()) ? CONFIRMED : HELD;
            if (!Objects.equals(discount, wanted)) {
                boolean sent = switch (wanted) {
                    case CONFIRMED -> discounts.confirm(ref);
                    case RELEASED -> discounts.release(ref);
                    default -> true; // a hold needs nothing; it runs out by itself if the order is never paid
                };
                if (sent) {
                    discount = wanted;
                } else {
                    done = false;
                }
            }
        }

        // only if nobody changed the order meanwhile; otherwise it is looked at again on the next run
        orders.markEventsPublished(order.getId(), order.getVersion(), !done, reco, discount);
    }
}
