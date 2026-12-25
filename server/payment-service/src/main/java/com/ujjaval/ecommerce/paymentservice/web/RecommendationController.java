package com.ujjaval.ecommerce.paymentservice.web;

import com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/**
 * "Customers also bought": ids of products that were ordered together with the given ones, from real orders.
 * Only product ids leave this service, never who bought them or how often; the catalog supplies the cards.
 */
@RestController
public class RecommendationController {

    private static final List<PaymentStatus> PLACED =
            List.of(PaymentStatus.CASH_DUE, PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED);

    private final CustomerOrderRepository orders;

    public RecommendationController(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    @GetMapping("/recommendations/bought-together")
    public List<Long> boughtTogether(@RequestParam String productIds, @RequestParam(defaultValue = "8") int limit) {
        List<Long> ids = Arrays.stream(productIds.split(",")).map(String::trim).filter(s -> s.matches("\\d{1,18}"))
                .map(Long::valueOf).distinct().limit(20).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        return orders.boughtTogether(ids, PLACED, FulfillmentStatus.CANCELLED,
                PageRequest.of(0, Math.max(1, Math.min(limit, 24))));
    }
}
