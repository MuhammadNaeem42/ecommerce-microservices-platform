package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.entity.*;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.SubOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Map;

/**
 * Moves one package of an order along: accepted, packed, shipped, delivered, or rejected. Sellers act on their own
 * packages and only forwards; the store's admins act on any package and can also set one back. Each change holds
 * the order's row lock, so two people (or a seller and a cancelling customer) can't act on the same order at once.
 */
@Service
public class SubOrderService {

    private static final Logger log = LoggerFactory.getLogger(SubOrderService.class);

    /** Who is acting: a seller on their shop's packages (sellerId), or an admin (sellerId null). */
    public record Actor(String username, Long sellerId) {
        public static Actor admin(String username) {
            return new Actor(username, null);
        }

        public static Actor seller(String username, Long sellerId) {
            return new Actor(username, sellerId);
        }

        boolean isAdmin() {
            return sellerId == null;
        }
    }

    public enum Action { ACCEPT, PACK, SHIP, DELIVER }

    private final CustomerOrderRepository orders;
    private final SubOrderRepository subOrders;
    private final RefundService refunds;
    private final OrderCancellation cancellation;
    private final StockSyncService stockSync;
    private final TransactionTemplate tx;

    public SubOrderService(CustomerOrderRepository orders, SubOrderRepository subOrders, RefundService refunds,
                           OrderCancellation cancellation, StockSyncService stockSync, TransactionTemplate tx) {
        this.orders = orders;
        this.subOrders = subOrders;
        this.refunds = refunds;
        this.cancellation = cancellation;
        this.stockSync = stockSync;
        this.tx = tx;
    }

    /** The order of a seller's package: 404 for anyone else's, so other shops' package numbers stay private. */
    public Long orderIdFor(Long subOrderId, Actor actor) {
        if (actor.isAdmin()) {
            return subOrders.findById(subOrderId).map(s -> s.getOrder().getId())
                    .orElseThrow(SubOrderService::notFound);
        }
        return subOrders.findOrderIdForSeller(subOrderId, actor.sellerId()).orElseThrow(SubOrderService::notFound);
    }

    /**
     * A step forward. carrier and trackingNumber are for SHIP: a shipped package can be shipped again to correct
     * them. DELIVER needs it shipped first, unless an admin does it.
     */
    public void advance(Long subOrderId, Action action, String carrier, String trackingNumber, Actor actor) {
        Long orderId = orderIdFor(subOrderId, actor);
        tx.executeWithoutResult(status -> {
            CustomerOrder order = orders.lockById(orderId).orElseThrow(SubOrderService::notFound);
            SubOrder sub = checked(order, subOrderId);
            SubOrderStatus now = sub.getStatus();
            Instant at = Instant.now();
            switch (action) {
                case ACCEPT -> {
                    if (now != SubOrderStatus.NEW) {
                        throw conflict("This order was already accepted.");
                    }
                    sub.moveTo(SubOrderStatus.ACCEPTED, at);
                }
                case PACK -> {
                    if (now != SubOrderStatus.NEW && now != SubOrderStatus.ACCEPTED) {
                        throw conflict(now == SubOrderStatus.PACKED ? "This order is already packed."
                                : "This order has already been sent.");
                    }
                    sub.moveTo(SubOrderStatus.PACKED, at);
                }
                case SHIP -> {
                    String c = trim(carrier);
                    if (c == null) {
                        throw new ApiException(HttpStatus.BAD_REQUEST, "Enter the courier.",
                                Map.of("carrier", "Enter the courier."));
                    }
                    if (now == SubOrderStatus.DELIVERED && !actor.isAdmin()) {
                        throw conflict("This order was delivered.");
                    }
                    if (!now.isSent()) {
                        sub.moveTo(SubOrderStatus.SHIPPED, at);
                    }
                    sub.setCarrier(c);
                    sub.setTrackingNumber(trim(trackingNumber));
                }
                case DELIVER -> {
                    if (now == SubOrderStatus.DELIVERED) {
                        throw conflict("This order was already delivered.");
                    }
                    if (now != SubOrderStatus.SHIPPED && !actor.isAdmin()) {
                        throw conflict("Ship the order before marking it delivered.");
                    }
                    sub.moveTo(SubOrderStatus.DELIVERED, at);
                }
            }
            order.syncFulfillment();
        });
        log.info("Package {} of order {}: {} by {}", subOrderId, orderId, action, actor.username());
    }

    /**
     * Admins only: puts a package at any step, before or after where it is (a parcel that came back, a mistake).
     * carrier and trackingNumber replace the package's when given.
     */
    public void setStatus(Long orderId, Long subOrderId, SubOrderStatus next, String carrier, String trackingNumber) {
        if (next == null || !next.isLive()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Use \"Reject\" to stop a package, or \"Cancel order\" for the whole order.");
        }
        tx.executeWithoutResult(status -> {
            CustomerOrder order = orders.lockById(orderId).orElseThrow(SubOrderService::notFound);
            SubOrder sub = checked(order, subOrderId);
            sub.moveTo(next, Instant.now());
            if (carrier != null) {
                sub.setCarrier(trim(carrier));
            }
            if (trackingNumber != null) {
                sub.setTrackingNumber(trim(trackingNumber));
            }
            order.syncFulfillment();
        });
    }

    /**
     * The seller (or the store) can't send a package: it is taken out of the order, its items go back in stock, and
     * the customer gets its share back (a card refund, or less to pay for cash on delivery). The last package left
     * cancels the whole order instead, refunding delivery too.
     */
    public void reject(Long subOrderId, String reason, Actor actor) {
        String why = trim(reason);
        if (why == null || why.length() < 3) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Tell the customer why it can't be sent.",
                    Map.of("reason", "Tell the customer why it can't be sent."));
        }
        if (why.length() > 500) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Keep the reason under 500 characters.",
                    Map.of("reason", "Keep the reason under 500 characters."));
        }
        Long orderId = orderIdFor(subOrderId, actor);
        record Outcome(boolean wholeOrder, long refund) {
        }
        Outcome outcome = tx.execute(status -> {
            CustomerOrder order = orders.lockById(orderId).orElseThrow(SubOrderService::notFound);
            SubOrder sub = checked(order, subOrderId);
            if (!sub.getStatus().isOpen()) {
                throw conflict(sub.getStatus() == SubOrderStatus.DELIVERED ? "This order was delivered, so it can't be rejected."
                        : "This order has already been sent, so it can't be rejected.");
            }
            if (order.liveSubOrders().size() == 1) {
                return new Outcome(true, 0);
            }
            sub.reject(why, actor.username(), Instant.now());
            long refund = 0;
            if (order.getPaymentStatus() == PaymentStatus.CASH_DUE) {
                order.takeOffBill(sub);
                sub.setRefundCents(sub.netCents());
            } else if (order.getPaymentStatus().isPaid()) {
                refund = Math.min(sub.netCents(), order.refundableCents());
            }
            order.syncFulfillment();
            return new Outcome(false, refund);
        });
        if (outcome.wholeOrder()) {
            cancellation.cancel(orderId, why, actor.username(), subOrderId);
            log.info("Package {} rejected by {}: the whole order {} is cancelled", subOrderId, actor.username(), orderId);
            return;
        }
        log.info("Package {} of order {} rejected by {}", subOrderId, orderId, actor.username());
        stockSync.restockRejected(subOrderId);
        if (outcome.refund() > 0) {
            long refunded;
            try {
                refunded = refunds.refund(orderId, outcome.refund(), "Package rejected: " + why, actor.username());
            } catch (ApiException e) {
                log.error("Package {} of order {} was rejected but its refund failed; refund it from the admin panel: {}",
                        subOrderId, orderId, e.getMessage());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "The order was rejected, but the card refund didn't go "
                        + "through. The store has been told and will refund the customer.");
            }
            tx.executeWithoutResult(status -> orders.lockById(orderId).flatMap(o -> o.subOrder(subOrderId))
                    .ifPresent(s -> {
                        s.setRefundCents(refunded);
                        s.getOrder().touch();
                    }));
        }
    }

    /** The package, after checking its order is one that can be worked on. */
    private static SubOrder checked(CustomerOrder order, Long subOrderId) {
        SubOrder sub = order.subOrder(subOrderId).orElseThrow(SubOrderService::notFound);
        if (order.getFulfillmentStatus() == FulfillmentStatus.CANCELLED) {
            throw conflict("This order was cancelled" + (order.getCancelReason() == null ? "."
                    : ": " + order.getCancelReason().replaceAll("[.!?]+$", "") + "."));
        }
        if (!order.getPaymentStatus().isConfirmed() || order.getPaymentStatus() == PaymentStatus.REFUNDED) {
            throw conflict("Only paid or cash on delivery orders can be sent.");
        }
        if (!sub.isLive()) {
            throw conflict("This order was " + (sub.getStatus() == SubOrderStatus.REJECTED ? "rejected." : "cancelled."));
        }
        return sub;
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Order not found.");
    }

    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
