package com.ujjaval.ecommerce.paymentservice.service;

import com.ujjaval.ecommerce.paymentservice.client.CatalogClient;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.StockLine;
import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.entity.StockStatus;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Takes stock from the catalog once an order is paid. If the catalog cannot be reached the order stays
 * NOT_RESERVED and is retried every minute. If an item sold out in the meantime, the order is cancelled
 * and refunded in full automatically.
 */
@Service
public class StockSyncService {

    static final String SOLD_OUT_REASON =
            "An item in this order sold out before the payment completed. The full amount has been refunded.";

    private static final Logger log = LoggerFactory.getLogger(StockSyncService.class);

    private final CustomerOrderRepository orders;
    private final CatalogClient catalog;
    private final RefundService refunds;
    private final TransactionTemplate tx;

    public StockSyncService(CustomerOrderRepository orders, CatalogClient catalog, RefundService refunds,
                            TransactionTemplate tx) {
        this.orders = orders;
        this.catalog = catalog;
        this.refunds = refunds;
        this.tx = tx;
    }

    public void ensureReserved(Long orderId) {
        record Pending(String ref, List<StockLine> lines) {
        }
        Pending pending = tx.execute(status -> orders.findById(orderId)
                .filter(o -> o.getPaymentStatus() == PaymentStatus.PAID)
                .filter(o -> o.getStockStatus() == StockStatus.NOT_RESERVED)
                .filter(o -> o.getFulfillmentStatus() != FulfillmentStatus.CANCELLED)
                .map(o -> new Pending(o.stockReference(), o.getItems().stream()
                        .map(i -> new StockLine(i.getProductId(), i.getQuantity())).toList()))
                .orElse(null));
        if (pending == null) {
            return;
        }

        ReserveOutcome outcome = catalog.reserve(pending.ref(), pending.lines());
        switch (outcome) {
            case RESERVED -> tx.executeWithoutResult(s -> orders.findById(orderId)
                    .ifPresent(o -> o.setStockStatus(StockStatus.RESERVED)));
            case SHORTAGE -> {
                tx.executeWithoutResult(s -> orders.findById(orderId).ifPresent(o -> {
                    o.setStockStatus(StockStatus.SHORTAGE);
                    o.setFulfillmentStatus(FulfillmentStatus.CANCELLED);
                    o.setCancelReason(SOLD_OUT_REASON);
                    o.setCancelledAt(Instant.now());
                }));
                try {
                    refunds.refund(orderId, null, "Sold out", "system");
                } catch (ApiException e) {
                    log.error("Order {} could not be refunded automatically, refund it from the admin panel: {}",
                            orderId, e.getMessage());
                }
            }
            case UNAVAILABLE -> {
                // retried by retryPending()
            }
        }
    }

    @Scheduled(fixedDelayString = "${stock.retry-interval-ms:60000}", initialDelayString = "${stock.retry-interval-ms:60000}")
    public void retryPending() {
        List<Long> ids = orders.findIdsAwaitingStock(PaymentStatus.PAID, StockStatus.NOT_RESERVED,
                Instant.now().minus(Duration.ofSeconds(30)), PageRequest.of(0, 50));
        ids.forEach(id -> {
            try {
                ensureReserved(id);
            } catch (RuntimeException e) {
                log.warn("Stock retry for order {} failed: {}", id, e.getMessage());
            }
        });
    }

    /** Returns stock for a cancelled order. */
    public void release(CustomerOrder order) {
        if (order.getStockStatus() == StockStatus.RESERVED && catalog.release(order.stockReference())) {
            order.setStockStatus(StockStatus.RELEASED);
        }
    }
}
