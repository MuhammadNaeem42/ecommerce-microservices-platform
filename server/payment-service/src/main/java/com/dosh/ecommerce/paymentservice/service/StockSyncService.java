package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.client.CatalogClient;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.StockLine;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.entity.StockStatus;
import com.dosh.ecommerce.paymentservice.entity.SubOrderStatus;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.SubOrderRepository;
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
 * Takes stock from the catalog once an order is paid (card) or placed (cash on delivery). If the catalog
 * cannot be reached the order stays NOT_RESERVED and is retried every minute. If an item sold out in the
 * meantime, the order is cancelled, and a card payment is refunded in full automatically.
 */
@Service
public class StockSyncService {

    static final String SOLD_OUT_REASON =
            "An item in this order sold out before the payment completed. The full amount has been refunded.";
    static final String SOLD_OUT_CASH_REASON =
            "An item in this order sold out before we could set it aside. Nothing is due for this order.";
    private static final List<PaymentStatus> HOLDS_STOCK = List.of(PaymentStatus.PAID, PaymentStatus.CASH_DUE);

    private static final Logger log = LoggerFactory.getLogger(StockSyncService.class);

    private final CustomerOrderRepository orders;
    private final SubOrderRepository subOrders;
    private final CatalogClient catalog;
    private final RefundService refunds;
    private final TransactionTemplate tx;

    public StockSyncService(CustomerOrderRepository orders, SubOrderRepository subOrders, CatalogClient catalog,
                            RefundService refunds, TransactionTemplate tx) {
        this.orders = orders;
        this.subOrders = subOrders;
        this.catalog = catalog;
        this.refunds = refunds;
        this.tx = tx;
    }

    public void ensureReserved(Long orderId) {
        record Pending(String ref, List<StockLine> lines) {
        }
        Pending pending = tx.execute(status -> orders.findById(orderId)
                .filter(o -> HOLDS_STOCK.contains(o.getPaymentStatus()))
                .filter(o -> o.getStockStatus() == StockStatus.NOT_RESERVED)
                .filter(o -> o.getFulfillmentStatus() != FulfillmentStatus.CANCELLED)
                .map(o -> new Pending(o.stockReference(), o.getItems().stream()
                        .map(i -> new StockLine(i.getProductId(), i.getVariantId(), i.getQuantity())).toList()))
                .orElse(null));
        if (pending == null) {
            return;
        }

        ReserveOutcome outcome = catalog.reserve(pending.ref(), pending.lines());
        switch (outcome) {
            case RESERVED -> tx.executeWithoutResult(s -> orders.findById(orderId)
                    .ifPresent(o -> o.setStockStatus(StockStatus.RESERVED)));
            case SHORTAGE -> {
                boolean paid = Boolean.TRUE.equals(tx.execute(s -> orders.findById(orderId).map(o -> {
                    o.setStockStatus(StockStatus.SHORTAGE);
                    o.cancelAll(o.getPaymentStatus().isPaid() ? SOLD_OUT_REASON : SOLD_OUT_CASH_REASON, Instant.now());
                    return o.getPaymentStatus().isPaid();
                }).orElse(false)));
                if (!paid) {
                    return;
                }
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
        List<Long> ids = orders.findIdsAwaitingStock(HOLDS_STOCK, StockStatus.NOT_RESERVED,
                Instant.now().minus(Duration.ofSeconds(30)), PageRequest.of(0, 50));
        ids.forEach(id -> {
            try {
                ensureReserved(id);
            } catch (RuntimeException e) {
                log.warn("Stock retry for order {} failed: {}", id, e.getMessage());
            }
        });
    }

    /**
     * Puts a rejected package's items back in stock, once (the catalog keeps the reference). The order's reservation
     * always covers every package, so this waits while the order's stock is not taken yet, and does nothing for an
     * order whose whole reservation was given back (cancelled). Retried every minute until the catalog answers.
     */
    public void restockRejected(Long subOrderId) {
        record Job(String ref, String orderRef, List<StockLine> lines) {
        }
        Job job = tx.execute(status -> subOrders.findById(subOrderId)
                .filter(s -> s.getStatus() == SubOrderStatus.REJECTED && s.getRestocked() == null)
                .map(s -> {
                    CustomerOrder o = s.getOrder();
                    if (o.getStockStatus() == StockStatus.NOT_RESERVED && o.getFulfillmentStatus() != FulfillmentStatus.CANCELLED) {
                        return null; // reserved later with every package, then put back
                    }
                    if (o.getStockStatus() != StockStatus.RESERVED || o.getFulfillmentStatus() == FulfillmentStatus.CANCELLED) {
                        subOrders.markRestocked(s.getId(), false);
                        return null;
                    }
                    return new Job("suborder-" + s.getId(), o.stockReference(), s.getItems().stream()
                            .map(i -> new StockLine(i.getProductId(), i.getVariantId(), i.getQuantity())).toList());
                })
                .orElse(null));
        if (job == null) {
            return;
        }
        switch (catalog.restock(job.ref(), job.orderRef(), job.lines())) {
            case DONE -> subOrders.markRestocked(subOrderId, true);
            case REFUSED -> {
                log.error("The catalog refused to put package {} back in stock; check its products' stock by hand.", subOrderId);
                subOrders.markRestocked(subOrderId, false);
            }
            case UNAVAILABLE -> {
                // retried by retryRejected()
            }
        }
    }

    @Scheduled(fixedDelayString = "${stock.retry-interval-ms:60000}", initialDelayString = "${stock.retry-interval-ms:60000}")
    public void retryRejected() {
        subOrders.findIdsToRestock(SubOrderStatus.REJECTED, PageRequest.of(0, 50)).forEach(id -> {
            try {
                restockRejected(id);
            } catch (RuntimeException e) {
                log.warn("Restocking package {} failed: {}", id, e.getMessage());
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
