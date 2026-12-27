package com.dosh.ecommerce.recommendationservice.service;

import com.dosh.ecommerce.recommendationservice.entity.PurchaseLine;
import com.dosh.ecommerce.recommendationservice.repository.PurchaseLineRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/** The purchase history this service learns from, fed by payment-service as orders are placed or withdrawn. */
@Service
public class PurchaseService {

    public static final int MAX_SEEDS = 20;
    public static final int MAX_RESULTS = 24;

    private final PurchaseLineRepository lines;

    public PurchaseService(PurchaseLineRepository lines) {
        this.lines = lines;
    }

    /** Records (or replaces) a placed order. Sending the same order again changes nothing. */
    @Transactional
    public void orderPlaced(String orderRef, Collection<Long> productIds, Instant placedAt) {
        lines.deleteByOrderRef(orderRef);
        lines.flush();
        Instant when = placedAt == null ? Instant.now() : placedAt;
        new LinkedHashSet<>(productIds).forEach(id -> lines.save(new PurchaseLine(orderRef, id, when)));
    }

    /** The order was cancelled or fully refunded: it no longer counts. Unknown orders are ignored. */
    @Transactional
    public void orderWithdrawn(String orderRef) {
        lines.deleteByOrderRef(orderRef);
    }

    @Transactional(readOnly = true)
    public List<Long> boughtTogether(List<Long> productIds, int limit) {
        List<Long> seeds = productIds.stream().distinct().limit(MAX_SEEDS).toList();
        if (seeds.isEmpty()) {
            return List.of();
        }
        return lines.boughtTogether(seeds, PageRequest.of(0, Math.max(1, Math.min(limit, MAX_RESULTS))));
    }
}
