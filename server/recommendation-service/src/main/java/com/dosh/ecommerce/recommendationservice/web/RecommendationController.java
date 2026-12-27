package com.dosh.ecommerce.recommendationservice.web;

import com.dosh.ecommerce.recommendationservice.service.PurchaseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

@RestController
public class RecommendationController {

    public record PlacedOrder(@NotEmpty @Size(max = 50) List<@NotNull Long> productIds, Instant placedAt) {
    }

    private final PurchaseService purchases;

    public RecommendationController(PurchaseService purchases) {
        this.purchases = purchases;
    }

    /**
     * "Customers also bought": product ids that appear in the same placed orders as the given ones (comma-separated),
     * most shared orders first. Ids only; the store gets names, prices and stock from the catalog.
     */
    @GetMapping("/bought-together")
    public List<Long> boughtTogether(@RequestParam String productIds, @RequestParam(defaultValue = "8") int limit) {
        List<Long> ids = Arrays.stream(productIds.split(",")).map(String::trim).filter(s -> s.matches("\\d{1,18}"))
                .map(Long::valueOf).toList();
        return purchases.boughtTogether(ids, limit);
    }

    // ---- fed by payment-service ----

    @PutMapping("/internal/purchases/{orderRef}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void orderPlaced(@PathVariable @Pattern(regexp = "[A-Za-z0-9-]{1,40}") String orderRef,
                            @Valid @RequestBody PlacedOrder order) {
        purchases.orderPlaced(orderRef, order.productIds(), order.placedAt());
    }

    @DeleteMapping("/internal/purchases/{orderRef}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void orderWithdrawn(@PathVariable String orderRef) {
        purchases.orderWithdrawn(orderRef);
    }
}
