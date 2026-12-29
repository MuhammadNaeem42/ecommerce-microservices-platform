package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.entity.SubOrder;
import com.dosh.ecommerce.paymentservice.entity.SubOrderStatus;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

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
        cancel(id, reason, actor, null);
    }

    /**
     * rejectedSubOrderId: the package whose rejection cancels the order (it was the last one left); it is marked
     * rejected rather than cancelled, with the reason.
     */
    public void cancel(Long id, String reason, String actor, Long rejectedSubOrderId) {
        CustomerOrder current = orders.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));
        if (!current.getPaymentStatus().isConfirmed()) {
            throw new ApiException(HttpStatus.CONFLICT, "Only placed orders can be cancelled.");
        }
        if (current.getFulfillmentStatus() == FulfillmentStatus.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "This order is already cancelled.");
        }
        boolean cashDue = current.getPaymentStatus() == PaymentStatus.CASH_DUE;
        List<SubOrder> live = current.liveSubOrders();
        boolean split = live.size() > 1;
        if (live.stream().anyMatch(s -> s.getStatus() == SubOrderStatus.DELIVERED)) {
            throw new ApiException(HttpStatus.CONFLICT, split
                    ? "Part of this order was delivered. Reject the packages that haven't been sent, or issue a refund."
                    : cashDue
                    ? "This order was delivered. Record the cash payment, or set it back to Shipped if the parcel came back."
                    : "This order has already shipped. Issue a refund instead.");
        }
        // A cash order that was shipped can still be refused at the door; cancelling it restocks the items.
        if (!cashDue && live.stream().anyMatch(s -> s.getStatus().isSent())) {
            throw new ApiException(HttpStatus.CONFLICT, split
                    ? "Part of this order has already shipped. Reject the packages that haven't, or issue a refund."
                    : "This order has already shipped. Issue a refund instead.");
        }
        if (current.getPaymentStatus().isPaid() && current.refundableCents() > 0) {
            refunds.refund(id, null, reason, actor);
        }
        tx.executeWithoutResult(status -> {
            CustomerOrder order = orders.findById(id).orElseThrow();
            Instant now = Instant.now();
            if (rejectedSubOrderId != null) {
                order.subOrder(rejectedSubOrderId).ifPresent(s -> s.reject(reason, actor, now));
            }
            order.cancelAll(reason, now);
            stockSync.release(order);
        });
    }
}
