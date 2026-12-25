package com.ujjaval.ecommerce.paymentservice.service;

import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;

/**
 * Cancels an order: refunds what was paid, returns the items to stock and tells the customer why.
 * Used by the admin panel and by customers cancelling their own orders before they ship.
 */
@Service
public class OrderCancellation {

    private final CustomerOrderRepository orders;
    private final RefundService refunds;
    private final StockSyncService stockSync;
    private final TransactionTemplate tx;

    public OrderCancellation(CustomerOrderRepository orders, RefundService refunds, StockSyncService stockSync,
                             TransactionTemplate tx) {
        this.orders = orders;
        this.refunds = refunds;
        this.stockSync = stockSync;
        this.tx = tx;
    }

    /** A signed-in customer can cancel a placed order until the store starts preparing it. */
    public static boolean customerMayCancel(CustomerOrder o) {
        return o.getUsername() != null && o.getPaymentStatus().isConfirmed()
                && o.getFulfillmentStatus() == FulfillmentStatus.UNFULFILLED;
    }

    public void cancel(Long id, String reason, String actor) {
        CustomerOrder current = orders.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));
        if (!current.getPaymentStatus().isConfirmed()) {
            throw new ApiException(HttpStatus.CONFLICT, "Only placed orders can be cancelled.");
        }
        boolean cashDue = current.getPaymentStatus() == PaymentStatus.CASH_DUE;
        switch (current.getFulfillmentStatus()) {
            case CANCELLED -> throw new ApiException(HttpStatus.CONFLICT, "This order is already cancelled.");
            case DELIVERED -> throw new ApiException(HttpStatus.CONFLICT, cashDue
                    ? "This order was delivered. Record the cash payment, or set it back to Shipped if the parcel came back."
                    : "This order has already shipped. Issue a refund instead.");
            // A cash order that was shipped can still be refused at the door; cancelling it restocks the items.
            case SHIPPED -> {
                if (!cashDue) {
                    throw new ApiException(HttpStatus.CONFLICT, "This order has already shipped. Issue a refund instead.");
                }
            }
            default -> {
            }
        }
        if (current.getPaymentStatus().isPaid() && current.refundableCents() > 0) {
            refunds.refund(id, null, reason, actor);
        }
        tx.executeWithoutResult(status -> {
            CustomerOrder order = orders.findById(id).orElseThrow();
            order.setFulfillmentStatus(FulfillmentStatus.CANCELLED);
            order.setCancelReason(reason);
            order.setCancelledAt(Instant.now());
            stockSync.release(order);
        });
    }
}
